package com.rose.assistant

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rose.assistant.agent.CodeAgent
import com.rose.assistant.agent.EpisodeAgent
import com.rose.assistant.agent.EpisodeBuilder
import com.rose.assistant.agent.IntentRouter
import com.rose.assistant.agent.MemoryAgent
import com.rose.assistant.agent.RoseAgent
import com.rose.assistant.agent.RoseIntent
import com.rose.assistant.agent.ThreadAgent
import com.rose.assistant.api.ChatClient
import com.rose.assistant.api.ChatMessage
import com.rose.assistant.api.GitHubClient
import com.rose.assistant.automation.ApkInstaller
import com.rose.assistant.automation.BatchService
import com.rose.assistant.automation.DangerousActions
import com.rose.assistant.automation.DigestBuilder
import com.rose.assistant.automation.DigestGate
import com.rose.assistant.automation.DigestScheduler
import com.rose.assistant.automation.FollowUpScheduler
import com.rose.assistant.automation.FollowUpService
import com.rose.assistant.automation.InstalledApps
import com.rose.assistant.automation.PhoneClock
import com.rose.assistant.automation.ReminderScheduler
import com.rose.assistant.automation.RoseApp
import com.rose.assistant.automation.RoseEyes
import com.rose.assistant.automation.Scenario
import com.rose.assistant.automation.ScenarioScheduler
import com.rose.assistant.automation.ScenarioStore
import com.rose.assistant.automation.ScenarioRunner
import com.rose.assistant.data.ActionCard
import com.rose.assistant.data.ActionStyle
import com.rose.assistant.data.AttachmentKind
import com.rose.assistant.data.AttachmentStore
import com.rose.assistant.data.ChatAttachment
import com.rose.assistant.data.ChatRepository
import com.rose.assistant.data.ChatRow
import com.rose.assistant.data.CommandText
import com.rose.assistant.data.DEFAULT_PERSONALITY
import com.rose.assistant.data.DailyGate
import com.rose.assistant.data.KNOWLEDGE_PATH
import com.rose.assistant.data.MAX_ATTACHMENTS
import com.rose.assistant.data.MemoryStore
import com.rose.assistant.data.PendingAttachment
import com.rose.assistant.data.RoseSettings
import com.rose.assistant.data.SalesRepository
import com.rose.assistant.data.SettingsStore
import com.rose.assistant.data.VOICE_PIPER
import com.rose.assistant.data.VOICE_SYSTEM
import com.rose.assistant.data.fitToLimit
import com.rose.assistant.data.isTextFileName
import com.rose.assistant.data.memory.Episode
import com.rose.assistant.data.memory.EpisodeStore
import com.rose.assistant.data.memory.GreetingBuilder
import com.rose.assistant.data.memory.MemoryContext
import com.rose.assistant.data.memory.MemorySync
import com.rose.assistant.data.memory.StoryThreadStore
import com.rose.assistant.data.reminders.ClockCommand
import com.rose.assistant.data.reminders.ClockCommands
import com.rose.assistant.data.reminders.ClockTime
import com.rose.assistant.data.reminders.Reminder
import com.rose.assistant.data.reminders.ReminderStore
import com.rose.assistant.data.self.SelfAgent
import com.rose.assistant.data.self.SelfStore
import com.rose.assistant.data.reminders.TimeParser
import com.rose.assistant.data.notes.KeepDraft
import com.rose.assistant.data.notes.Note
import com.rose.assistant.data.notes.NoteCommand
import com.rose.assistant.data.notes.NoteCommands
import com.rose.assistant.data.notes.NoteStore
import com.rose.assistant.place.ErrandParser
import com.rose.assistant.place.ErrandStore
import com.rose.assistant.place.PlaceService
import com.rose.assistant.place.PlaceState
import com.rose.assistant.inbox.RoseNotificationListener
import com.rose.assistant.schedule.ScheduleClient
import com.rose.assistant.schedule.ScheduleSnapshot
import com.rose.assistant.schedule.ScheduleText
import com.rose.assistant.schedule.SchoolSchedule
import com.rose.assistant.ui.IslandService
import com.rose.assistant.ui.RoseWidget
import com.rose.assistant.vision.ScreenNarrator
import com.rose.assistant.voice.OfflineSpeech
import com.rose.assistant.voice.PiperEngine
import com.rose.assistant.voice.PiperVoice
import com.rose.assistant.voice.SpeechHelper
import com.rose.assistant.voice.Voice
import com.rose.assistant.voice.VoiceFiles
import com.rose.assistant.voice.MicArbiter
import com.rose.assistant.wake.WakeWordService
import com.rose.assistant.wake.WakeWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.Calendar
import java.util.Locale

enum class RoseStatus { IDLE, LISTENING, THINKING, SPEAKING }

data class UiMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    /** Абсолютный путь к первому фото: совместимость со старым островком. */
    val image: String? = null,
    /** "report" рисуется карточкой обхода. */
    val kind: String? = null,
    val payload: String? = null,
    /** Время сообщения: по нему видно, что было вчера, а что сейчас. */
    val createdAt: Long = 0L,
    /** Эмодзи-реакция, которую поставил человек. */
    val reaction: String? = null,
    /** Все вложения сообщения: фото и текстовые файлы. */
    val attachments: List<ChatAttachment> = emptyList(),
)

class RoseViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val memory = MemoryStore(app)
    private val client = ChatClient()
    private val github = GitHubClient()
    private val chat = ChatRepository(app)
    private val scheduleClient = ScheduleClient(app)
    private val episodeStore = EpisodeStore(app)
    private val threadStore = StoryThreadStore(app)
    private val memorySync = MemorySync(app)
    private val goSessionId = "ses_rose_" + java.util.UUID.randomUUID().toString().replace("-", "")

    var settings by mutableStateOf(store.load())
        private set

    /** Последний снимок расписания ЧКТ: для настроек и ответов. */
    var scheduleSnapshot by mutableStateOf<ScheduleSnapshot?>(null)
        private set

    var scheduleLoading by mutableStateOf(false)
        private set

    var scheduleError by mutableStateOf<String?>(null)
        private set

    /** Растёт при изменении памяти, чтобы настройки перерисовались. */
    var memoryRevision by mutableStateOf(0)
        private set

    /** Растёт, когда появился или очищен дневник. */
    var episodeRevision by mutableStateOf(0)
        private set

    /** Состояние синхронизации памяти с GitHub: короткая строка для настроек. */
    var memorySyncStatus by mutableStateOf("")
        private set

    var memorySyncBusy by mutableStateOf(false)
        private set

    /** Растёт при правках сценариев, чтобы раздел настроек перерисовался. */
    var scenarioRevision by mutableStateOf(0)
        private set

    /** Растёт при правках напоминаний. */
    var reminderRevision by mutableStateOf(0)
        private set

    /** Растёт при правках копилки заметок. */
    var noteRevision by mutableStateOf(0)
        private set

    var status by mutableStateOf(RoseStatus.IDLE)
        private set

    var messages by mutableStateOf<List<UiMessage>>(emptyList())
        private set

    var partial by mutableStateOf("")
        private set

    var banner by mutableStateOf<String?>(null)
        private set

    var showSettings by mutableStateOf(false)
        private set

    /** 0..1 пока качается живой голос, null когда не качается. */
    var voiceProgress by mutableStateOf<Float?>(null)
        private set

    var voiceError by mutableStateOf<String?>(null)

    /** 0..1 пока качается новый голос Supertonic. */
    var supertonicProgress by mutableStateOf<Float?>(null)

    var supertonicError by mutableStateOf<String?>(null)
        private set

    /** 0..1 пока качается модель слова «Роуз». */
    var wakeProgress by mutableStateOf<Float?>(null)
        private set

    var wakeError by mutableStateOf<String?>(null)
        private set

    /** Текст, который Rose говорит прямо сейчас (шаг, комментарий). */
    var narration by mutableStateOf("")
        private set

    /**
     * Короткая весть на пару секунд: «Тише…», «Остановила». Живёт только
     * в островке и ничего не пишет в переписку, чтобы стоп был тихим.
     */
    var notice by mutableStateOf("")
        private set

    /** Задача идёт прямо сейчас: островок показывает шаги и кнопку стоп. */
    var taskActive by mutableStateOf(false)
        private set

    /** Номер текущего шага задачи, 0 пока задача не началась. */
    var taskStep by mutableStateOf(0)
        private set

    /** Всего шагов в задаче, 0 значит без лимита. */
    var taskMax by mutableStateOf(0)
        private set

    /** Текст в поле ввода: диктовка падает сюда, отправка по кнопке. */
    var draft by mutableStateOf("")
        private set

    /** Громкость голоса 0..1 для живой анимации. */
    var level by mutableStateOf(0f)
        private set

    /** 0..1 пока качается модель офлайн-распознавания. */
    var asrProgress by mutableStateOf<Float?>(null)
        private set

    var asrError by mutableStateOf<String?>(null)

    /** Причину сбоя живого голоса пишем в чат один раз за сессию. */
    private var piperFailureLogged = false

    /** Действие, которое ждёт «да»: сейчас это отправка сообщения. */
    private var pendingSend: (suspend () -> String)? = null
    private var pendingSendAt = 0L
    private var pendingSendPackage: String? = null

    /**
     * Мы уже спросили «во сколько?» или «на сколько?». Следующая реплика с
     * временем должна поставить будильник или таймер, а не уйти в болтовню:
     * вчера на «на 9:30» модель просто сказала «поставила», а будильника не было.
     */
    private var pendingClockKind: ClockCommand.Kind? = null
    private var pendingClockAt = 0L

    /**
     * Тело команды, когда она собрана из продолжения («на 9:30» после вопроса).
     * Нужно, чтобы в историю попала реальная реплика человека, а не наша склейка.
     */
    private var overrideBody: String? = null

    /** Текущая команда глаз/рук и текущий ответ модели: их можно остановить. */
    private var eyesJob: Job? = null
    private var replyJob: Job? = null

    /** Весть в островке гаснет сама, её таймер живёт здесь. */
    private var noticeJob: Job? = null

    /** Вложения, выбранные в поле ввода, но ещё не отправленные. */
    var pendingAttachments by mutableStateOf<List<PendingAttachment>>(emptyList())
        private set

    private val speech = SpeechHelper(
        context = app,
        onPartial = { partial = it },
        onResult = { text, confidence -> appendDictation(text, confidence) },
        onLevel = { level = it },
        onError = { dictationError(it) },
        onFinished = { finishDictation() },
    )

    @Volatile private var offlineActive = false
    private var offlineEngine: OfflineSpeech? = null

    /**
     * Речь распознана неуверенно: шум, тихий голос, обрывки. Обычный разговор
     * не прерываем, но опасные действия придерживаем и личный контекст
     * не подкладываем в промпт.
     */
    @Volatile private var voiceUnclear = false

    /** Меньше этого — считаем, что расслышали плохо. */
    private val voiceSoftMin = 0.55f

    /** Речь из островка уходит сразу в команду, а не в скрытое поле ввода. */
    @Volatile private var directDictation = false

    /** Нажали «стоп и отправить»: распознанное сразу уйдёт в чат. */
    @Volatile private var sendAfterStop = false

    private fun offline(): OfflineSpeech = offlineEngine ?: OfflineSpeech(
        context = getApplication(),
        onPartial = { partial = it },
        onResult = { text, confidence -> appendDictation(text, confidence) },
        onLevel = { level = it },
        onError = { dictationError(it) },
        onFinished = { finishDictation() },
    ).also { offlineEngine = it }

    /**
     * Диктовка кладёт текст в поле, а не отправляет сама. Если система обрезала
     * на полуслове, человек жмёт микрофон ещё раз: кусок дописывается с пробелом.
     */
    private fun appendDictation(text: String, confidence: Float = 1f) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        // Хвост от «Розы» или случайный слог не должен становиться командой.
        // Короткие «да», «нет», «ок» — это ответы, их не трогаем.
        if (clean.length < 3 && clean.lowercase() !in SHORT_VOICE_OK) {
            CrashLog.write("asr", "обрывок отброшен: «$clean»")
            partial = ""
            return
        }
        // Человек ещё раз позвал по имени, а не сказал просьбу.
        if (WakeWords.isOnlyName(clean)) {
            CrashLog.write("asr", "имя без просьбы отброшено: «$clean»")
            partial = ""
            return
        }
        if (confidence < voiceSoftMin) {
            voiceUnclear = true
            CrashLog.write("asr", "неуверенно q=$confidence: ${clean.take(120)}")
        }
        if (directDictation) {
            directDictation = false
            partial = ""
            onSendText(clean)
            return
        }
        if (sendAfterStop) {
            sendAfterStop = false
            partial = ""
            onSendText(clean)
            return
        }
        draft = if (draft.isBlank()) clean else draft.trimEnd() + " " + clean
        partial = ""
    }

    private fun finishDictation() {
        directDictation = false
        sendAfterStop = false
        MicArbiter.release(MicArbiter.Owner.ASR)
        partial = ""
        level = 0f
        if (status == RoseStatus.LISTENING) status = RoseStatus.IDLE
    }

    private fun dictationError(message: String) {
        directDictation = false
        sendAfterStop = false
        MicArbiter.release(MicArbiter.Owner.ASR)
        banner = message
        partial = ""
        level = 0f
        status = RoseStatus.IDLE
    }

    init {
        cleanupRemovedVoice()
        loadHistory()
        // Через launch, а не напрямую: конструктор может собраться внутри
        // read-only snapshot (первый доступ к rose из snapshotFlow островка),
        // а refreshSchedule пишет scheduleLoading. Запись оттуда роняет процесс.
        if (settings.scheduleEnabled) {
            viewModelScope.launch { refreshSchedule(force = false) }
        }
        syncMemoryOnStart()
    }

    /** MMS убрали: вычищаем его сотню мегабайт у тех, кто успел скачать. */
    private fun cleanupRemovedVoice() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                File(app.filesDir, LEGACY_MMS_DIR).deleteRecursively()
            }.getOrNull()
        }
    }

    private fun loadHistory() {
        viewModelScope.launch {
            var digestText: String? = null
            val loaded = withContext(Dispatchers.IO) {
                val existing = chat.load()
                if (existing.isEmpty()) {
                    chat.insert(
                        fromUser = false,
                        text = "Привет. Я Rose. Пиши текстом или говори голосом, я рядом. " +
                            "Обход по базе и отчёты живут в разделе «Работа».",
                    )
                    chat.load()
                } else {
                    digestText = maybePostDigest()
                    if (digestText != null) chat.load() else existing
                }
            }
            messages = loaded.map {
                UiMessage(
                    it.id,
                    it.fromUser,
                    it.text,
                    imagePath(it.image),
                    it.kind,
                    it.payload,
                    it.createdAt,
                    it.reaction,
                    it.attachments,
                )
            }
            val digest = digestText
            if (digest != null && settings.readDigest) {
                speak(digest)
            }
            maybePostDailyBrief()
            buildEpisodes()
        }
    }

    /** Перечитать переписку: фоновые записи (партии, входящие) видны без перезапуска. */
    fun reloadChat() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { chat.load() }
            messages = loaded.map {
                UiMessage(
                    it.id,
                    it.fromUser,
                    it.text,
                    imagePath(it.image),
                    it.kind,
                    it.payload,
                    it.createdAt,
                    it.reaction,
                    it.attachments,
                )
            }
        }
    }

    /** Поставить или убрать эмодзи-реакцию на сообщение. */
    fun setReaction(id: Long, reaction: String?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { chat.setReaction(id, reaction) }
            messages = messages.map {
                if (it.id == id) it.copy(reaction = reaction) else it
            }
        }
    }

    /**
     * Утренняя сводка: один раз в день, после 9 утра, приходит сообщением в чат.
     * Текст собирает общий DigestBuilder, чтобы сервис по будильнику и открытие
     * приложения говорили одно и то же.
     */
    private fun maybePostDigest(): String? {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour < 9) return null
        val app = getApplication<Application>()
        if (DigestGate.wasSentToday(app)) return null
        val text = runCatching { DigestBuilder.collect(app) }.getOrNull()
        if (text.isNullOrBlank()) return null
        chat.insert(fromUser = false, text = text)
        DigestGate.markSent(app)
        return text
    }

    fun openSettings() {
        showSettings = true
    }

    fun closeSettings() {
        showSettings = false
    }

    fun dismissBanner() {
        banner = null
    }

    fun permissionDenied() {
        banner = "Без доступа к микрофону я не услышу. Разреши его в настройках Android."
    }

    fun saveSettings(new: RoseSettings) {
        val clean = new.copy(
            apiUrl = new.apiUrl.trim(),
            apiKey = new.apiKey.trim(),
            model = new.model.trim(),
            personality = new.personality.ifBlank { DEFAULT_PERSONALITY },
            knowledge = new.knowledge.ifBlank { store.bundledKnowledge() },
            speechRate = new.speechRate.coerceIn(0.6f, 1.6f),
            speechPitch = new.speechPitch.coerceIn(0.7f, 1.4f),
            readIncoming = new.readIncoming,
            readDigest = new.readDigest,
            wakeEnabled = new.wakeEnabled,
        )
        settings = clean
        store.save(clean)
        if (clean.voiceMode != VOICE_SYSTEM &&
            VoiceFiles.installedFor(getApplication(), clean.voiceMode)
        ) {
            viewModelScope.launch {
                val voice = PiperVoice.of(clean.voiceMode)
                val error = withContext(Dispatchers.IO) {
                    PiperEngine.ensureLoaded(getApplication(), voice)
                }
                if (error != null) voiceError = "Живой голос не завёлся: $error"
            }
        }
    }

    /**
     * Тянет знания о хозяине из репозитория (knowledge/owner.md) и сохраняет
     * их на телефоне. Возвращает строку для экрана «Характер».
     */
    suspend fun pullKnowledge(): String {
        if (settings.githubToken.isBlank()) {
            error("Нужен токен GitHub: «Настройки» → «Код на телефоне».")
        }
        val text = github.readFile(settings, KNOWLEDGE_PATH)
            ?: error("В репозитории нет файла $KNOWLEDGE_PATH.")
        val clean = text.trim()
        if (clean.isBlank()) error("Файл $KNOWLEDGE_PATH пустой.")
        saveSettings(settings.copy(knowledge = clean))
        return "Знания обновились: ${clean.length} знаков."
    }

    fun usePiperVoice() {
        if (!VoiceFiles.piperInstalled(getApplication())) {
            downloadPiperVoice()
            return
        }
        settings = settings.copy(voiceMode = VOICE_PIPER)
        store.save(settings)
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                PiperEngine.ensureLoaded(getApplication())
            }
            if (error != null) voiceError = "Живой голос не завёлся: $error"
        }
    }

    fun useSystemVoice() {
        settings = settings.copy(voiceMode = VOICE_SYSTEM)
        store.save(settings)
    }

    fun useSupertonicVoice() {
        if (!VoiceFiles.supertonicInstalled(getApplication())) {
            downloadSupertonicVoice()
            return
        }
        settings = settings.copy(voiceMode = VoiceFiles.VOICE_SUPERTONIC)
        store.save(settings)
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                PiperEngine.ensureLoaded(getApplication(), PiperVoice.SUPERTONIC)
            }
            if (error != null) supertonicError = "Голос Supertonic не завёлся: $error"
        }
    }

    fun downloadSupertonicVoice() {
        if (supertonicProgress != null) return
        supertonicError = null
        supertonicProgress = 0f
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ok = withContext(Dispatchers.IO) {
                VoiceFiles.download(
                    context = app,
                    urlString = VoiceFiles.SUPERTONIC_URL,
                    targetDir = VoiceFiles.supertonicDir(app),
                ) { progress -> supertonicProgress = progress }
            }
            supertonicProgress = null
            if (ok) {
                settings = settings.copy(voiceMode = VoiceFiles.VOICE_SUPERTONIC)
                store.save(settings)
                val loadError = withContext(Dispatchers.IO) {
                    PiperEngine.ensureLoaded(app, PiperVoice.SUPERTONIC)
                }
                if (loadError != null) {
                    supertonicError = "Скачалось, но движок не поднялся: $loadError"
                }
            } else {
                supertonicError = "Не скачалось. Проверь связь и попробуй ещё раз."
            }
        }
    }

    fun previewVoice(draft: RoseSettings) {
        Voice.stop()
        Voice.speak(
            getApplication(),
            draft,
            "Привет. Я Rose. Так я звучу.",
            onPiperError = { error -> voiceError = "Живой голос не завёлся: $error" },
        )
    }

    fun setReadIncoming(enabled: Boolean) {
        settings = settings.copy(readIncoming = enabled)
        store.save(settings)
    }

    fun setReadDigest(enabled: Boolean) {
        settings = settings.copy(readDigest = enabled)
        store.save(settings)
    }

    /** Утренняя сводка по будильнику: приходит сама, даже когда Rose закрыта. */
    fun setDigestEnabled(enabled: Boolean) {
        settings = settings.copy(digestEnabled = enabled)
        store.save(settings)
        DigestScheduler.ensureScheduled(getApplication())
    }

    /** Память сама: тихо вытаскивает факты из переписки. */
    fun setAutoMemory(enabled: Boolean) {
        settings = settings.copy(autoMemory = enabled)
        store.save(settings)
    }

    fun downloadPiperVoice() {
        if (voiceProgress != null) return
        voiceError = null
        voiceProgress = 0f
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ok = withContext(Dispatchers.IO) {
                VoiceFiles.download(
                    context = app,
                    urlString = VoiceFiles.PIPER_URL,
                    targetDir = VoiceFiles.piperDir(app),
                ) { progress -> voiceProgress = progress }
            }
            voiceProgress = null
            if (ok) {
                settings = settings.copy(voiceMode = VOICE_PIPER)
                store.save(settings)
                val loadError = withContext(Dispatchers.IO) { PiperEngine.ensureLoaded(app) }
                if (loadError != null) {
                    voiceError = "Скачалось, но движок не поднялся: $loadError"
                }
            } else {
                voiceError = "Не скачалось. Проверь связь и попробуй ещё раз."
            }
        }
    }

    /** Быстрое сохранение настроек без перезагрузки голоса. */
    fun updateSettings(transform: (RoseSettings) -> RoseSettings) {
        settings = transform(settings)
        store.save(settings)
    }

    // ---------- Расписание ЧКТ ----------

    fun refreshSchedule(force: Boolean = true) {
        if (scheduleLoading) return
        scheduleLoading = true
        scheduleError = null
        viewModelScope.launch {
            val snapshot = runCatching { scheduleClient.load(force) }.getOrNull()
            scheduleSnapshot = snapshot
            scheduleLoading = false
            if (snapshot == null) {
                scheduleError = "Не получилось скачать расписание. Проверь интернет."
            } else if (snapshot.stale) {
                scheduleError = "Сеть не ответила, показываю сохранённую копию."
            }
        }
    }

    fun setScheduleEnabled(enabled: Boolean) {
        updateSettings { it.copy(scheduleEnabled = enabled) }
        if (enabled) refreshSchedule(force = false)
    }

    fun setScheduleGroup(group: String) {
        updateSettings { it.copy(scheduleGroup = group.trim()) }
    }

    fun setScheduleTalk(enabled: Boolean) {
        updateSettings { it.copy(scheduleTalk = enabled) }
    }

    fun setRitualsEnabled(enabled: Boolean) {
        updateSettings { it.copy(ritualsEnabled = enabled) }
    }

    fun setVoiceGestures(enabled: Boolean) {
        updateSettings { it.copy(voiceGestures = enabled) }
    }

    fun scheduleGroups(): List<String> = scheduleSnapshot?.schedule?.groups().orEmpty()

    fun scheduleTodayLine(): String? {
        val snapshot = scheduleSnapshot ?: return null
        val group = settings.scheduleGroup.trim()
        if (group.isBlank()) return null
        return ScheduleText.morning(snapshot.schedule, group, LocalDate.now())
    }

    fun scheduleTomorrowLine(): String? {
        val snapshot = scheduleSnapshot ?: return null
        val group = settings.scheduleGroup.trim()
        if (group.isBlank()) return null
        return ScheduleText.tomorrowLine(snapshot.schedule, group)
    }

    private fun isScheduleQuestion(body: String): Boolean {
        val text = body.lowercase(Locale.ROOT)
        if (text.contains("расписание") || text.contains("занятия")) return true
        val pairs = text.contains("пара") || text.contains("пары") || text.contains("пару")
        if (!pairs) return false
        return listOf(
            "сегодня", "завтра", "сейчас", "первая", "первую", "когда",
            "сколько", "какие", "есть ли", "во сколько",
        ).any { text.contains(it) }
    }

    private fun moodGuess(): String {
        val text = messages.asReversed()
            .filter { it.fromUser }
            .take(6)
            .joinToString(" ") { it.text.lowercase(Locale.ROOT) }
        val guess = when {
            listOf("бесит", "злюсь", "ненавиж", "достал", "надоел").any {
                text.contains(it)
            } -> "злишься или накопилось"

            listOf("устал", "не выспал", "вымотал", "спать", "тяжело").any {
                text.contains(it)
            } -> "устал и держишься на характере"

            listOf("груст", "жаль", "обидно", "плохо").any {
                text.contains(it)
            } -> "немного грустно, но ты не хочешь это показывать"

            listOf("рад", "класс", "супер", "хорошо", "ура", "люблю").any {
                text.contains(it)
            } -> "довольный, и это видно"

            else -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                if (hour >= 22 || hour < 6) {
                    "ты уже на пределе, но ещё держишься"
                } else {
                    "спокойный рабочий режим, без резких перепадов"
                }
            }
        }
        return "Моя догадка: $guess. Если мимо, скажи, и я запомню."
    }

    private suspend fun scheduleAnswer(body: String): String {
        if (!settings.scheduleEnabled) {
            return "Расписание выключено. Включи его в настройках, раздел «Расписание»."
        }
        val group = settings.scheduleGroup.trim()
        if (group.isBlank()) {
            return "Сначала выбери группу в настройках, раздел «Расписание»."
        }
        val snapshot = scheduleClient.load(force = false)
            ?: return "Не получилось скачать расписание. Проверь интернет."
        scheduleSnapshot = snapshot
        val stale = if (snapshot.stale) " Показываю сохранённую копию." else ""
        val schedule = snapshot.schedule
        val today = LocalDate.now()
        val text = body.lowercase(Locale.ROOT).replace('ё', 'е')
        val answer = when {
            text.contains("завтра") -> ScheduleText.fullDay(
                schedule,
                group,
                today.plusDays(1),
                "Завтра",
            ) ?: "На завтра расписания пока нет."

            text.contains("первая") || text.contains("первую") ||
                text.contains("во сколько") -> ScheduleText.first(
                schedule,
                group,
                today,
                "Сегодня",
            )

            text.contains("сейчас") -> ScheduleText.now(schedule, group, LocalTime.now())

            text.contains("сколько") -> {
                val day = schedule.day(today)
                val lessons = day?.lessons(group).orEmpty()
                if (day == null) {
                    "На сегодня расписания нет."
                } else if (lessons.isEmpty()) {
                    "Сегодня пар нет."
                } else {
                    ScheduleText.count(lessons.size) + ", первая в " +
                        ScheduleText.start(lessons.first()) + "."
                }
            }

            else -> ScheduleText.fullDay(schedule, group, today, "Сегодня")
                ?: "На сегодня расписания нет."
        }
        return answer + stale
    }

    private fun maybePostDailyBrief() {
        val app = getApplication<Application>()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour < 6) return
        val evening = hour >= 20
        val todayStart = LocalDate.now()
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        // Сводка уже начинается с «Доброе утро»: второе приветствие не нужно.
        val greeted = !evening && messages.lastOrNull()?.let {
            it.createdAt >= todayStart && it.text.startsWith("Добр")
        } == true
        val wantsGreeting = settings.ritualsEnabled && !greeted
        val wantsSchedule = settings.scheduleEnabled &&
            settings.scheduleGroup.isNotBlank() &&
            settings.scheduleTalk
        if (!wantsGreeting && !wantsSchedule) return
        if (DailyGate.wasSentToday(app, evening)) return

        viewModelScope.launch {
            val lastUserAt = messages.lastOrNull { it.fromUser }?.createdAt
            val gap = MemoryContext.gapDays(System.currentTimeMillis(), lastUserAt)
            val episode = if (!evening) {
                withContext(Dispatchers.IO) { episodeStore.recent(1).firstOrNull() }
            } else {
                null
            }
            val scheduleLine = if (wantsSchedule) {
                runCatching { scheduleClient.load(force = false) }.getOrNull()?.let { snapshot ->
                    scheduleSnapshot = snapshot
                    if (evening) {
                        ScheduleText.tomorrowLine(snapshot.schedule, settings.scheduleGroup)
                    } else {
                        ScheduleText.morning(
                            snapshot.schedule,
                            settings.scheduleGroup,
                            LocalDate.now(),
                        )
                    }
                }
            } else {
                null
            }

            val text = if (evening) {
                buildString {
                    if (wantsGreeting) append("Как прошёл день?")
                    scheduleLine?.let {
                        if (isNotEmpty()) append(' ')
                        append(it)
                    }
                }
            } else {
                buildString {
                    if (wantsGreeting) {
                        append(GreetingBuilder.hello(hour))
                        if (gap != null && gap >= 2) {
                            GreetingBuilder.silence(gap)?.let {
                                append(' ')
                                append(it)
                            }
                        }
                        episode?.let {
                            append(" Вчера: ")
                            append(it.summary.take(220))
                        }
                    }
                    scheduleLine?.let {
                        if (isNotEmpty()) append(' ')
                        append(it)
                    }
                }
            }
            if (text.isBlank()) return@launch

            val row = withContext(Dispatchers.IO) { chat.insert(fromUser = false, text = text) }
            appendMessage(row)
            DailyGate.markSent(app, evening)
        }
    }

    /** Догоняет дневник: раскладывает переписку по дням и сжимает пропущенные. */
    private fun buildEpisodes() {
        if (!settings.autoMemory) return
        viewModelScope.launch {
            val app = getApplication<Application>()
            val from = LocalDate.now().minusDays(7)
                .atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            val rows = withContext(Dispatchers.IO) { chat.loadSince(from) }
            val byDay = EpisodeBuilder.group(rows)
            val agent = EpisodeAgent(client)
            val added = withContext(Dispatchers.IO) {
                var any = false
                var built = 0
                for ((day, messages) in byDay) {
                    if (built >= 3) break
                    if (day >= LocalDate.now().toString()) continue
                    if (episodeStore.has(day)) continue
                    val summary = runCatching {
                        agent.summarize(settings, day, messages, EPISODE_SESSION)
                    }.getOrNull()
                    if (!summary.isNullOrBlank()) {
                        episodeStore.save(day, summary)
                        any = true
                    }
                    built++
                }
                any
            }
            if (added) touchEpisodes()
        }
    }

    fun episodes(): List<Episode> = runCatching { episodeStore.all(30) }.getOrDefault(emptyList())

    fun clearEpisodes() {
        val months = episodeStore.all(90).map { it.day.take(7) }.toSet()
        episodeStore.clear()
        memorySync.rememberClearedMonths(months)
        touchEpisodes()
    }

    /** Всё, что Rose должна помнить в этом ответе, одним блоком. */
    private suspend fun contextBlock(): String {
        val app = getApplication<Application>()
        val parts = ArrayList<String>()
        parts += MemoryContext.clock(
            System.currentTimeMillis(),
            messages.lastOrNull { it.fromUser }?.createdAt,
        )
        // Обстановка: время суток, дорога или игра, усталые короткие реплики.
        val recent = messages.filter { it.fromUser }.takeLast(2).map { it.text.trim().length }
        val situation = MemoryContext.situation(
            System.currentTimeMillis(),
            runCatching { RoseEyes.currentPackage() }.getOrNull(),
            recent,
            runCatching { PlaceState.phrase(getApplication()) }.getOrNull(),
        )
        CrashLog.write("ctx", "situation: ${situation.take(160)}")
        parts += situation
        // Её собственные вкусы: вспоминать к месту, не перечислять.
        SelfStore(app).promptBlock().takeIf { it.isNotBlank() }?.let { parts += it }
        memory.promptBlock().takeIf { it.isNotBlank() }?.let { parts += it }
        threadStore.promptBlock().takeIf { it.isNotBlank() }?.let { parts += it }
        MemoryContext.episodes(episodeStore.recent(3)).takeIf { it.isNotBlank() }?.let {
            parts += it
        }
        val reminders = runCatching {
            ReminderStore(app).upcoming().take(3)
        }.getOrDefault(emptyList())
        MemoryContext.reminders(reminders).takeIf { it.isNotBlank() }?.let { parts += it }
        val notes = runCatching {
            NoteStore(app).open().take(3)
        }.getOrDefault(emptyList())
        MemoryContext.notes(notes).takeIf { it.isNotBlank() }?.let { parts += it }
        // Открытые поручения: Rose знает, что человек собирался сделать.
        val errands = runCatching { ErrandStore(app).open().take(3) }.getOrDefault(emptyList())
        if (errands.isNotEmpty()) {
            parts += "Поручения по месту:\n" + errands.joinToString("\n") {
                "- ${ErrandParser.placeName(it.category)}: ${it.title}"
            }
        }
        if (parts.size > 1) {
            parts += "Это фон о хозяине и прошлых днях. Используй, если уместно, " +
                "и не пересказывай без вопроса."
        }
        return parts.joinToString("\n\n")
    }

    fun memoryFacts(): List<String> = memory.facts()

    fun addMemoryFact(text: String) {
        memory.addFact(text)
        touchMemory()
    }

    fun removeMemoryFact(text: String) {
        memory.removeFact(text)
        touchMemory()
    }

    fun clearMemory() {
        memory.clear()
        touchMemory()
    }

    // ---------- Память в GitHub ----------

    fun setMemorySyncEnabled(enabled: Boolean) {
        updateSettings { it.copy(memorySync = enabled) }
        if (enabled) syncMemoryNow()
    }

    fun setMemoryRepo(repo: String) {
        updateSettings { it.copy(memoryRepo = repo.trim()) }
    }

    /** Ручная синхронизация из настроек: тянем чужое и сразу отправляем своё. */
    fun syncMemoryNow() {
        if (memorySyncBusy) return
        if (settings.githubToken.isBlank()) {
            memorySyncStatus = "Нужен токен GitHub: Настройки → «Код на телефоне»."
            return
        }
        memorySyncBusy = true
        memorySyncStatus = "Синхронизирую…"
        viewModelScope.launch {
            val pulled = memorySync.pull(settings, memory, episodeStore, threadStore)
            if (pulled.changed) {
                memoryRevision++
                episodeRevision++
            }
            val result = if (pulled.ok) {
                memorySync.push(settings, memory, episodeStore, threadStore)
            } else {
                pulled
            }
            memorySyncStatus = result.message
            memorySyncBusy = false
        }
    }

    /** На старте тянем память тихо: разговор не должен ждать сеть. */
    private fun syncMemoryOnStart() {
        if (!memorySync.isReady(settings)) return
        viewModelScope.launch {
            delay(1200)
            val pulled = memorySync.pull(settings, memory, episodeStore, threadStore)
            if (pulled.changed) {
                memoryRevision++
                episodeRevision++
            }
            val result = if (pulled.ok) {
                memorySync.push(settings, memory, episodeStore, threadStore)
            } else {
                pulled
            }
            memorySyncStatus = result.message
        }
    }

    /** Изменения копятся и уходят одним заходом, а не по коммиту на факт. */
    private var memoryPushJob: Job? = null

    private fun scheduleMemoryPush() {
        if (!memorySync.isReady(settings)) return
        memoryPushJob?.cancel()
        memoryPushJob = viewModelScope.launch {
            delay(2500)
            val result = memorySync.push(settings, memory, episodeStore, threadStore)
            memorySyncStatus = result.message
        }
    }

    private fun touchMemory() {
        memoryRevision++
        scheduleMemoryPush()
    }

    private fun touchEpisodes() {
        episodeRevision++
        scheduleMemoryPush()
    }

    // ---------- Копилка заметок ----------

    fun notes(): List<Note> =
        runCatching { NoteStore(getApplication()).all() }.getOrDefault(emptyList())

    fun openNotes(): List<Note> = notes().filter { !it.done }

    private fun findNote(notes: List<Note>, query: String): Note? =
        notes.firstOrNull { looselyMatches(it.text, query) }

    /** Мягкое совпадение: «работу» находит «работает», «сантехнику» находит «сантехник». */
    private fun looselyMatches(text: String, query: String): Boolean {
        val t = text.lowercase(Locale.ROOT).replace('ё', 'е')
        val q = query.lowercase(Locale.ROOT).replace('ё', 'е').trim()
        if (q.isBlank()) return false
        if (t.contains(q) || q.contains(t)) return true
        return q.split(Regex("[^а-яa-z0-9]+"))
            .filter { it.length >= 4 }
            .any { word -> t.contains(word.take(4)) }
    }

    fun addNote(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        NoteStore(getApplication()).insert(clean)
        noteRevision++
        if (settings.keepNotes) KeepDraft.open(getApplication(), clean)
    }

    fun toggleNote(note: Note) {
        NoteStore(getApplication()).setDone(note.id, !note.done)
        noteRevision++
    }

    fun deleteNote(id: Long) {
        NoteStore(getApplication()).delete(id)
        noteRevision++
    }

    fun clearNotes() {
        NoteStore(getApplication()).deleteAll()
        noteRevision++
    }

    fun refreshReminders() {
        reminderRevision++
    }

    // ---------- Сценарии и тихий обход ----------

    fun scenarios(): List<Scenario> =
        runCatching { ScenarioStore(getApplication()).all() }.getOrDefault(emptyList())

    /** Перечитать сценарии: после фонового прогона экран настроек обновляется. */
    fun refreshScenarios() {
        scenarioRevision++
    }

    fun setScenarioEnabled(id: Long, enabled: Boolean) {
        val store = ScenarioStore(getApplication())
        store.setEnabled(id, enabled)
        val scenario = store.byId(id)
        if (scenario != null) {
            if (enabled) {
                ScenarioScheduler.schedule(getApplication(), scenario, store)
            } else {
                ScenarioScheduler.cancel(getApplication(), id)
            }
        }
        scenarioRevision++
    }

    fun setScenarioSchedule(id: Long, intervalMinutes: Int, windowStart: Int, windowEnd: Int) {
        val store = ScenarioStore(getApplication())
        store.setSchedule(id, intervalMinutes, windowStart, windowEnd)
        store.byId(id)?.let { ScenarioScheduler.schedule(getApplication(), it, store) }
        scenarioRevision++
    }

    fun setScenarioDeepPass(id: Long, enabled: Boolean) {
        val store = ScenarioStore(getApplication())
        store.setDeepPass(id, enabled)
        store.byId(id)?.let { ScenarioScheduler.schedule(getApplication(), it, store) }
        scenarioRevision++
    }

    // ---------- Напоминания, будильники и таймеры ----------

    fun reminders(): List<Reminder> =
        runCatching { ReminderStore(getApplication()).upcoming() }.getOrDefault(emptyList())

    fun allReminders(): List<Reminder> =
        runCatching { ReminderStore(getApplication()).all() }.getOrDefault(emptyList())

    fun reminderLabel(reminder: Reminder): String = reminder.label()

    fun deleteReminder(id: Long) {
        ReminderStore(getApplication()).delete(id)
        ReminderScheduler.cancel(getApplication(), id)
        reminderRevision++
    }

    fun deleteAllReminders() {
        val store = ReminderStore(getApplication())
        store.all().forEach { ReminderScheduler.cancel(getApplication(), it.id) }
        store.deleteAll()
        reminderRevision++
    }

    fun reminderSummary(): String {
        val list = reminders()
        if (list.isEmpty()) return "Напоминаний пока нет."
        val lines = list.take(8).joinToString("\n") { reminder ->
            "• ${reminder.label()}: ${reminder.text}"
        }
        val tail = if (list.size > 8) "\nИ ещё ${list.size - 8}." else ""
        return "Напоминания:\n$lines$tail"
    }

    /** Кнопка «Запустить сейчас» в настройках. */
    fun runScenarioNow(id: Long) {
        val store = ScenarioStore(getApplication())
        val scenario = store.byId(id) ?: return
        runWatchNow("чек", scenario, store)
    }

    fun monitoredPackages(): Set<String> = settings.monitoredPackages()

    fun setMonitorPackages(packages: Set<String>) {
        val raw = packages.map { it.trim() }.filter { it.isNotBlank() }
            .sorted()
            .joinToString(",")
        updateSettings { it.copy(monitorPackages = raw) }
    }

    /** Островок с лицом: включение сразу поднимает или гасит службу. */
    fun setIslandPosition(x: Float, y: Float) {
        settings = settings.copy(
            islandX = x.coerceIn(0f, 1f),
            islandY = y.coerceIn(0f, 1f),
        )
        store.save(settings)
    }

    fun setIslandEnabled(enabled: Boolean) {
        settings = settings.copy(islandEnabled = enabled)
        store.save(settings)
        val app = getApplication<Application>()
        if (enabled) {
            if (Settings.canDrawOverlays(app)) {
                IslandService.start(app)
            } else {
                runCatching {
                    app.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${app.packageName}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        } else {
            IslandService.stop(app)
        }
    }

    fun setKeepNotes(enabled: Boolean) {
        settings = settings.copy(keepNotes = enabled)
        store.save(settings)
    }

    /** Место: служба поднимается только когда человек включил понимание. */
    fun setPlaceEnabled(enabled: Boolean) {
        settings = settings.copy(placeEnabled = enabled)
        store.save(settings)
        val app = getApplication<Application>()
        if (enabled) PlaceService.start(app) else PlaceService.stop(app)
    }

    fun markHome() {
        PlaceState.markHome(getApplication())
    }

    fun markWork() {
        PlaceState.markWork(getApplication())
    }

    /** Версия списка вкусов: экран «О Rose» обновляется после правок. */
    var tasteRevision by mutableStateOf(0)
        private set

    fun tastes(): List<SelfStore.Taste> =
        runCatching { SelfStore(getApplication()).tastes() }.getOrDefault(emptyList())

    fun removeTaste(id: Long) {
        SelfStore(getApplication()).remove(id)
        tasteRevision++
    }

    fun pinTaste(id: Long, pinned: Boolean) {
        SelfStore(getApplication()).pin(id, pinned)
        tasteRevision++
    }

    /**
     * Тихо посмотреть, не сложился ли у неё новый вкус. Только её собственные
     * слова, только повторение с эмоцией. Ошибки не должны ломать разговор.
     */
    private fun learnTastes(reply: String) {
        val app = getApplication<Application>()
        val now = System.currentTimeMillis()
        val lively = messages.count {
            it.fromUser && now - it.createdAt < 2 * 60 * 60_000L
        } >= 6
        viewModelScope.launch(Dispatchers.Default) {
            runCatching { SelfAgent.review(app, listOf(reply), lively) }
                .onSuccess { if (it > 0) tasteRevision++ }
        }
    }

    fun setWakeEnabled(enabled: Boolean) {
        settings = settings.copy(wakeEnabled = enabled)
        store.save(settings)
        val app = getApplication<Application>()
        if (!enabled) {
            WakeWordService.stop(app)
            return
        }
        if (VoiceFiles.asrInstalled(app)) {
            WakeWordService.start(app)
        } else {
            downloadWakeModel(andThenStart = true)
        }
    }

    private fun downloadWakeModel(andThenStart: Boolean) {
        if (wakeProgress != null) return
        wakeError = null
        wakeProgress = 0f
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ok = withContext(Dispatchers.IO) {
                VoiceFiles.download(
                    context = app,
                    urlString = VoiceFiles.ASR_URL,
                    targetDir = VoiceFiles.asrDir(app),
                ) { progress -> wakeProgress = progress }
            }
            wakeProgress = null
            if (ok) {
                if (andThenStart) WakeWordService.start(app)
            } else {
                wakeError = "Модель не скачалась. Проверь связь и попробуй ещё раз."
            }
        }
    }

    fun downloadWakeModel() {
        downloadWakeModel(andThenStart = settings.wakeEnabled)
    }

    fun setOfflineAsr(enabled: Boolean) {
        settings = settings.copy(offlineAsr = enabled)
        store.save(settings)
    }

    /** Своё распознавание речи: ~22 МБ, работает без Google и без интернета. */
    fun downloadAsrModel() {
        if (asrProgress != null) return
        asrError = null
        asrProgress = 0f
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ok = withContext(Dispatchers.IO) {
                VoiceFiles.download(
                    context = app,
                    urlString = VoiceFiles.ASR_URL,
                    targetDir = VoiceFiles.asrDir(app),
                ) { progress -> asrProgress = progress }
            }
            asrProgress = null
            if (!ok) asrError = "Не скачалось. Проверь связь и попробуй ещё раз."
        }
    }

    /** Позвали по слову «Роуз»: сразу слушаем. */
    fun onWake() {
        if (status == RoseStatus.LISTENING) return
        if (!settings.isConfigured) {
            banner = "Сначала заполни настройки: адрес API, ключ и модель."
            showSettings = true
            return
        }
        Voice.stop()
        startListening()
    }

    fun onMicTap() {
        when (status) {
            RoseStatus.THINKING -> Unit
            RoseStatus.SPEAKING -> {
                Voice.stop()
                startListening()
            }
            RoseStatus.LISTENING -> if (offlineActive) offline().stop() else speech.stop()
            RoseStatus.IDLE -> startListening()
        }
    }

    /** Стоп на панели слушания: забрать уже сказанное в поле ввода. */
    fun stopListening() {
        if (status != RoseStatus.LISTENING) return
        sendAfterStop = false
        if (offlineActive) offline().stop() else speech.stop()
    }

    /** Стрелка отправки во время слушания: договорил и сразу отправил. */
    fun stopListeningAndSend() {
        if (status != RoseStatus.LISTENING) return
        sendAfterStop = true
        if (offlineActive) offline().stop() else speech.stop()
    }

    /** Крестик: отменить диктовку и выбросить распознанное. */
    fun cancelListening() {
        if (status != RoseStatus.LISTENING) return
        sendAfterStop = false
        directDictation = false
        if (offlineActive) offline().cancel() else speech.cancel()
        finishDictation()
    }

    /** Микрофон островка: распознанное сразу отправляется командой. */
    fun onIslandMic() {
        if (status == RoseStatus.THINKING || !settings.isConfigured) {
            directDictation = false
            if (!settings.isConfigured) onMicTap()
            return
        }
        directDictation = true
        onMicTap()
    }

    /**
     * Кнопка стоп на островке: обрывает шаги, речь и диктовку. Если ничего
     * не происходит, молчим: кнопки в простое и так не видно.
     *
     * 08.12: стоп больше не отвечает голосом. Раньше он глушил речь и тут же
     * говорил «Стою.», из-за чего казалось, что кнопка не работает. Теперь
     * во время речи просто тишина, а во время задачи тихая весть в пилюле.
     */
    fun requestStop() {
        if (status == RoseStatus.IDLE && !taskActive && partial.isBlank() && notice.isBlank()) return
        val wasTask = taskActive || status == RoseStatus.THINKING
        val wasSpeaking = status == RoseStatus.SPEAKING
        stopEverything()
        when {
            wasTask -> flashNotice("Остановила")
            wasSpeaking -> flashNotice("Тише…")
        }
    }

    /** Весть в островке на пару секунд, потом сама гаснет. */
    private fun flashNotice(text: String) {
        notice = text
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(2400)
            notice = ""
        }
    }

    /** Новая команда: старая весть «Тише…» больше не нужна. */
    private fun clearNotice() {
        noticeJob?.cancel()
        if (notice.isNotEmpty()) notice = ""
    }

    /**
     * Пока блок работает, островок в режиме задачи: шаги, полоска, стоп.
     * finally гарантирует сброс и при отмене («стоп» посреди шага).
     */
    private suspend fun taskSection(max: Int, block: suspend () -> String): String {
        taskActive = true
        taskStep = 0
        taskMax = max
        try {
            return block()
        } finally {
            taskActive = false
            taskStep = 0
            taskMax = 0
        }
    }

    /**
     * Приложить фото из галереи. Больше [MAX_ATTACHMENTS] не берём, а лишние
     * не читаем вовсе: на Pixel 6a десять полных снимков в RAM — верный OOM.
     */
    fun attachImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val room = fitToLimit(pendingAttachments.size, uris.size)
        if (room <= 0) {
            banner = "В одно сообщение помещается не больше $MAX_ATTACHMENTS вложений."
            return
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val taken = uris.take(room)
            val saved = withContext(Dispatchers.IO) {
                taken.mapNotNull { AttachmentStore.saveImage(app, it) }
            }
            pendingAttachments = (pendingAttachments + saved).take(MAX_ATTACHMENTS)
            when {
                uris.size > room ->
                    banner = "Взяла $room из ${uris.size}: больше $MAX_ATTACHMENTS не помещается."

                saved.size < taken.size ->
                    banner = "Не получилось прочитать ${taken.size - saved.size} фото. Попробуй ещё раз."

                else -> Unit
            }
        }
    }

    /** Приложить текстовые файлы и код: PDF и бинарники честно не берём. */
    fun attachFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val room = fitToLimit(pendingAttachments.size, uris.size)
        if (room <= 0) {
            banner = "В одно сообщение помещается не больше $MAX_ATTACHMENTS вложений."
            return
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val taken = uris.take(room)
            val result = withContext(Dispatchers.IO) {
                var skipped = 0
                val saved = taken.mapNotNull { uri ->
                    val name = AttachmentStore.displayName(app, uri)
                    if (name == null || !isTextFileName(name)) {
                        skipped++
                        null
                    } else {
                        AttachmentStore.saveText(app, uri).also {
                            if (it == null) skipped++
                        }
                    }
                }
                saved to skipped
            }
            pendingAttachments = (pendingAttachments + result.first).take(MAX_ATTACHMENTS)
            when {
                uris.size > room ->
                    banner = "Взяла $room из ${uris.size}: больше $MAX_ATTACHMENTS не помещается."

                result.second > 0 ->
                    banner = "Читаю текст и код (.md, .txt, .kt, .json…). " +
                        "Остальные файлы пока не открываю."

                else -> Unit
            }
        }
    }

    fun removeAttachment(index: Int) {
        val item = pendingAttachments.getOrNull(index) ?: return
        pendingAttachments = pendingAttachments.filterIndexed { i, _ -> i != index }
        viewModelScope.launch(Dispatchers.IO) { File(item.path).delete() }
    }

    fun clearAttachments() {
        val items = pendingAttachments
        pendingAttachments = emptyList()
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            items.forEach { File(it.path).delete() }
        }
    }

    /** Отправка текстом из поля ввода. Вложения можно приложить и без подписи. */
    fun onSendText(text: String) {
        val clean = text.trim()
        val attachments = pendingAttachments
        if (clean.isBlank() && attachments.isEmpty()) return
        if (clean.isNotBlank()) {
            // По этому логу видно, что именно услышало распознавание: без него
            // «router chat: text=» выглядел как потеря фразы.
            CrashLog.write("chat", "input len=${clean.length}: ${clean.take(180)}")
        }
        if (isStop(clean)) {
            stopEverything()
            answerTo(clean, "Стою.")
            return
        }
        if (status == RoseStatus.THINKING) {
            banner = "Я ещё думаю над предыдущим. Секунду."
            return
        }
        status = RoseStatus.THINKING
        Voice.stop()
        partial = ""
        // Флаг одноразовый: он относится к той реплике, что только что расслышали.
        val unclear = voiceUnclear
        voiceUnclear = false
        if (unclear) {
            // Разговор не обрываем, но действия на паузе: в шуме распознавание
            // легко путает «отправь» и «подожди». Личное в промпт не пойдёт.
            CrashLog.write("asr", "неуверенно, действия на паузе: ${clean.take(120)}")
            if (pendingSend != null || DangerousActions.isDangerous(clean)) {
                answerTo(clean, "Расслышала плохо. Повтори спокойно, что именно сделать.")
                return
            }
            sendToRose(clean, attachments, unclear = true)
            return
        }
        // Поручение по месту: «зайду в аптеку», «надо в банк». Запоминаем и
        // отвечаем сразу, без похода в модель: дело важнее разговора.
        if (attachments.isEmpty() && settings.placeEnabled) {
            val errand = ErrandParser.parse(clean)
            if (errand != null) {
                val added = runCatching {
                    ErrandStore(getApplication()).add(clean, errand.category)
                }.getOrDefault(false)
                if (added) {
                    val place = ErrandParser.placeName(errand.category)
                    sayAction(
                        raw = clean,
                        fact = "поручение записано: «${errand.title}», напомнить в месте «$place»",
                        fallbacks = listOf(
                            "Поняла. Напомню, когда будешь рядом.",
                            "Держу в голове. Скажу, когда окажешься рядом.",
                            "Запомнила, напомню в $place.",
                            "Хорошо, напомню в $place.",
                            "Пусть будет. Напомню, как подойдёшь.",
                        ),
                    )
                    return
                }
            }
        }
        // Если приложены фото или файлы, команды вроде «собери партию» не перехватываем.
        if (attachments.isEmpty() && handleCommand(clean)) return
        // Живая просьба: «напиши маме, что опаздываю». Роутер решает, действие
        // это или разговор, и при любом сбое возвращает нас в обычный чат.
        if (attachments.isEmpty() && settings.isConfigured && settings.smartCommands &&
            IntentRouter.looksLikeAction(clean)
        ) {
            routeIntent(clean)
            return
        }
        sendToRose(clean, attachments)
    }

    fun updateDraft(text: String) {
        // Человек правит руками: сомнение распознавания больше не про этот текст.
        if (text != draft) voiceUnclear = false
        draft = text
    }

    /** Отправка кнопкой: диктовка кладёт текст в поле и больше не улетает сама. */
    fun sendDraft() {
        val text = draft.trim()
        val attachments = pendingAttachments
        if (text.isBlank() && attachments.isEmpty()) return
        if (isStop(text)) {
            stopEverything()
            answerTo(text, "Стою.")
            return
        }
        if (status == RoseStatus.THINKING) {
            banner = "Я ещё думаю над предыдущим. Секунду."
            return
        }
        draft = ""
        onSendText(text)
    }

    private fun startListening() {
        if (!settings.isConfigured) {
            banner = "Сначала заполни настройки: адрес API, ключ и модель."
            showSettings = true
            return
        }
        banner = null
        clearNotice()
        partial = ""
        level = 0f
        MicArbiter.acquire(MicArbiter.Owner.ASR)
        status = RoseStatus.LISTENING
        offlineActive = settings.offlineAsr && VoiceFiles.asrInstalled(getApplication())
        if (offlineActive) offline().start() else speech.start()
    }

    /**
     * Живая фраза до действия. Роутер только предлагает: «chat» и любой сбой
     * уходят в обычный разговор, а исполнение идёт через те же глаза, руки и
     * подтверждения, что и короткие команды.
     */
    private fun routeIntent(raw: String) {
        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            banner = "Понимаю просьбу…"
            val intent = runCatching { IntentRouter(client).decide(settings, raw) }
                .getOrElse { error ->
                    if (error is CancellationException) throw error
                    CrashLog.write("router", "сбой: ${error.message ?: error.javaClass.simpleName}")
                    null
                }
            banner = null
            // Дальше исполнение заводит свои job'ы. Себя не отменяем: иначе
            // runPhoneAgent и глаза дёрнут cancel() по этому же job.
            replyJob = null
            CrashLog.write(
                "router",
                "${intent?.action ?: "null(chat)"}: app=${intent?.app.orEmpty()} " +
                    "text=${intent?.text.orEmpty()} count=${intent?.count ?: 0} " +
                    "raw=${raw.take(180)}",
            )
            if (intent == null) sendToRose(raw) else runIntent(raw, intent)
        }
    }

    /** Исполнители те же, что у коротких команд: без второй системы правил. */
    private fun runIntent(raw: String, intent: RoseIntent) {
        val app = intent.app.trim()
        when (intent.action) {
            IntentRouter.OPEN -> {
                if (app.isBlank()) {
                    sendToRose(raw)
                    return
                }
                eyesAction(raw) { openAndMaybeRead(app, false) }
            }

            IntentRouter.READ -> eyesAction(raw) {
                if (app.isBlank()) readScreenAnswer() else openAndMaybeRead(app, true)
            }

            IntentRouter.NOTIFICATIONS -> eyesAction(raw) {
                notificationsAnswer(RoseApp.byAlias(app))
            }

            IntentRouter.TAP -> {
                val target = intent.text.trim()
                if (target.isBlank()) {
                    sendToRose(raw)
                    return
                }
                if (DangerousActions.isDangerous(target)) {
                    askConfirm(
                        raw,
                        { RoseEyes.tap(target) },
                        "Нажать «$target»? Скажи «да» или «нет».",
                    )
                } else {
                    eyesAction(raw) { RoseEyes.tap(target) }
                }
            }

            IntentRouter.TYPE -> {
                val text = intent.text.trim()
                if (text.isBlank()) {
                    sendToRose(raw)
                    return
                }
                eyesAction(raw) { RoseEyes.type(text) }
            }

            IntentRouter.SEND -> askConfirm(
                raw,
                { RoseEyes.send() },
                "Отправить? Скажи «да» или «нет».",
            )

            IntentRouter.SCROLL -> eyesAction(raw) {
                scrollNarrated(down = !intent.up, count = intent.count)
            }

            IntentRouter.AGENT -> runPhoneAgent(raw, intent.text.trim().ifBlank { raw })

            else -> sendToRose(raw)
        }
    }

    /**
     * Приведение живой речи к команде: срезаем «Роуз», «Роза», «эй» и
     * «пожалуйста», чтобы варианты распознавания не ломали сравнение.
     */
    private fun normalizeCommand(raw: String): String =
        // «Роза, открой ютуб»: имя в начале не мешает понять просьбу.
        CommandText.normalize(raw)
            .replaceFirst(Regex("^(роза|роуз|роз)[, ]+"), "")
            .trim()

    /** Короткие команды без похода в модель: работают мгновенно и не тратят квоту. */
    /**
     * Выполнить команду, собранную из продолжения, но в историю записать
     * живую реплику человека. «На 9:30» останется «на 9:30», а не склейкой.
     */
    private fun runSynthetic(raw: String, synthetic: String): Boolean {
        overrideBody = synthetic
        return try {
            handleCommandInner(raw)
        } finally {
            overrideBody = null
        }
    }

    /** Отвечаем дальше по ветке, но уже с нормальным телом. */
    private fun handleCommand(raw: String): Boolean {
        // Одна сломанная команда не должна ронять приложение: раньше ошибка
        // инициализации TimeParser вылетала из этого места и убивала процесс.
        val hit = try {
            handleCommandInner(raw)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            CrashLog.write(
                "cmd",
                "crash: ${error.javaClass.simpleName}: ${error.message} | $raw",
            )
            answerTo(
                raw,
                "Сломалась на этой команде: ${error.message ?: error.javaClass.simpleName}.",
            )
            true
        }
        // Единственная честная точка: сработала локальная команда или фраза
        // ушла в модель. Раньше лог роутера показывал пустой text и путал.
        CrashLog.write(
            "cmd",
            (if (hit) "hit" else "no match") + " len=${raw.length}: ${raw.take(180)}",
        )
        return hit
    }

    private fun handleCommandInner(raw: String): Boolean {
        val cmd = normalizeCommand(raw)
        // Речь может начинаться с обращения и вежливых вставок.
        val body = overrideBody ?: cmd

        // Продолжение часов: мы уже спросили время, теперь его надо применить.
        pendingClockKind?.let { kind ->
            val fresh = System.currentTimeMillis() - pendingClockAt < 120_000
            if (!fresh) {
                pendingClockKind = null
            } else if (kind == ClockCommand.Kind.TIMER) {
                val seconds = TimeParser.parseDuration(body)
                if (seconds != null) {
                    pendingClockKind = null
                    return runSynthetic(raw, "поставь таймер на $seconds секунд")
                }
            } else {
                val clock = TimeParser.parseClock(body)
                if (clock != null) {
                    pendingClockKind = null
                    val text = TimeParser.clockText(clock)
                    return runSynthetic(raw, "поставь будильник на $text")
                }
            }
        }

        // Подтверждение опасного шага: «отправь» → «да»/«нет».
        pendingSend?.let { action ->
            val pending = action
            val askedAt = pendingSendAt
            val askedPackage = pendingSendPackage
            pendingSend = null
            pendingSendAt = 0L
            pendingSendPackage = null
            when {
                body == "да" || body == "подтверждаю" || body == "отправляй" -> {
                    eyesAction(raw) {
                        if (System.currentTimeMillis() - askedAt > 60_000) {
                            "Подтверждение устарело. Открой нужный экран и скажи «отправь» ещё раз."
                        } else {
                            val current = RoseEyes.currentPackage()
                            if (askedPackage != null && current != null && current != askedPackage) {
                                "Экран уже другой. Открой нужный чат и скажи «отправь» снова."
                            } else {
                                pending()
                            }
                        }
                    }
                    return true
                }

                body == "нет" || body == "отмена" || body == "не отправляй" -> {
                    answerTo(raw, "Хорошо, не отправляю.")
                    return true
                }

                // Сказал что-то другое, значит передумал: идём дальше по командам.
                else -> Unit
            }
        }

        fun answer(text: String) = answerTo(raw, text)
        // Успех действия подтверждаем живой фразой, а не шаблоном.
        fun act(fact: String, fallback: String, card: ActionCard? = null) =
            sayAction(raw, fact, listOf(fallback), card)

        fun act(fact: String, fallbacks: List<String>, card: ActionCard? = null) =
            sayAction(raw, fact, fallbacks, card)

        // Память между сессиями: «забудь всё» и «что ты помнишь» не отдаём модели.
        val cleanBody = body.trim('!', '.', ',', ' ')
        if (cleanBody == "забудь всё" || cleanBody == "очисти память" || cleanBody == "забудь все") {
            val months = episodeStore.all(90).map { it.day.take(7) }.toSet()
            memory.clear()
            episodeStore.clear()
            threadStore.clear()
            memorySync.rememberClearedMonths(months)
            touchMemory()
            episodeRevision++
            answer("Память и дневник очистила.")
            return true
        }
        if (cmd.contains("что ты помнишь") || cmd.contains("что помнишь") ||
            cmd.contains("твоя память")
        ) {
            val facts = memory.facts()
            val summary = memory.summary()
            val episodes = runCatching { episodeStore.recent(3) }.getOrDefault(emptyList())
            val diary = episodes.joinToString("; ") {
                "${MemoryContext.dayLabel(it.day)}: ${it.summary}"
            }
            answer(
                when {
                    facts.isEmpty() && summary.isBlank() && episodes.isEmpty() ->
                        "Пока ничего не запоминала."

                    facts.isNotEmpty() && episodes.isNotEmpty() ->
                        "Помню: " + facts.take(12).joinToString("; ") + ". Дневник: $diary."

                    facts.isNotEmpty() -> "Помню: " + facts.take(12).joinToString("; ") + "."

                    episodes.isNotEmpty() -> "Дневник: $diary."

                    else -> summary
                },
            )
            return true
        }

        // «Забудь про работу на кворке» — убирает один факт памяти.
        Regex("^забудь\\s+(?:про|об|о)\\s+(.+)$").find(cleanBody)?.let { match ->
            val query = match.groupValues[1].trim()
            val found = memory.facts().firstOrNull { looselyMatches(it, query) }
            if (found == null) {
                answer("Про «$query» в памяти ничего нет.")
            } else {
                memory.removeFact(found)
                touchMemory()
                answer("Забыла: $found.")
            }
            return true
        }

        // Расписание ЧКТ: отвечаем по публичному schedule.json, без модели.
        if (isScheduleQuestion(cleanBody)) {
            replyAction(raw) { scheduleAnswer(cleanBody) }
            return true
        }

        // Игра-ритуал: «угадай настроение». Догадка, не диагноз.
        if (cleanBody.contains("угадай настроение") ||
            cleanBody.contains("какое у меня настроение")
        ) {
            answer(moodGuess())
            return true
        }

        // «Запомни: тикток это MargyT» — свой синоним приложения.
        ALIAS_ADD.find(raw.trim())?.let { match ->
            val alias = match.groupValues[1].trim()
            val target = match.groupValues[2].trim()
            if (alias.isNotBlank() && target.isNotBlank()) {
                if (InstalledApps.find(getApplication(), target) != null) {
                    store.putAlias(alias, target)
                    answer("Запомнила: «$alias» это $target.")
                } else {
                    memory.addFact("$alias это $target")
                    touchMemory()
                    answer("Запомнила: $alias это $target.")
                }
                return true
            }
        }

        // «Запомни: я люблю кофе без сахара» — факт в память.
        if (body.startsWith("запомни ") || body.startsWith("запомни:")) {
            val fact = raw.replaceFirst(
                Regex("^.*?запомни[:,\\s]*", RegexOption.IGNORE_CASE),
                "",
            ).trim()
            if (fact.isNotBlank()) {
                memory.addFact(fact)
                touchMemory()
                answer("Запомнила: $fact.")
                return true
            }
        }

        ALIAS_FORGET.find(raw.trim())?.let { match ->
            val alias = match.groupValues[1].trim()
            if (alias.isNotBlank()) {
                if (store.aliases().containsKey(com.rose.assistant.data.aliasKey(alias))) {
                    store.removeAlias(alias)
                    answer("Забыла про «$alias».")
                } else {
                    answer("Такого названия не помню.")
                }
                return true
            }
        }

        // ---------- Копилка заметок ----------
        NoteCommands.parse(raw)?.let { command ->
            val noteStore = NoteStore(getApplication())
            when (command) {
                is NoteCommand.Add -> {
                    noteStore.insert(command.text)
                    noteRevision++
                    // Галочка «дублировать в Keep»: черновик с готовым текстом.
                    if (settings.keepNotes) {
                        KeepDraft.open(getApplication(), command.text)
                    }
                    act(
                        fact = "заметка создана: ${command.text}",
                        fallbacks = listOf(
                            "${command.text}. Записала.",
                            "Записала, не забуду: ${command.text}.",
                            "${command.text} — пусть висит в заметках.",
                            "Внесла: ${command.text}.",
                            "${command.text}. Держи в списке.",
                        ),
                        card = ActionCard(
                            type = "note",
                            label = "Заметка: ${command.text.take(40)}",
                            target = "notes",
                        ),
                    )
                }

                NoteCommand.ListAll -> {
                    val list = noteStore.all()
                    if (list.isEmpty()) {
                        answer("Заметок пока нет.")
                    } else {
                        val lines = buildList {
                            list.filter { !it.done }.forEach { add("• ${it.text}") }
                            list.filter { it.done }.take(6).forEach { add("✓ ${it.text}") }
                        }
                        answer("Заметки:\n" + lines.take(12).joinToString("\n"))
                    }
                }

                is NoteCommand.Done -> {
                    val found = findNote(noteStore.all(), command.query)
                    when {
                        found == null -> answer("Не нашла заметку про «${command.query}».")
                        found.done -> answer("Уже вычеркнуто: ${found.text}.")
                        else -> {
                            noteStore.setDone(found.id, true)
                            noteRevision++
                            answer("Вычеркнула: ${found.text}.")
                        }
                    }
                }

                is NoteCommand.Delete -> {
                    val found = findNote(noteStore.all(), command.query)
                    if (found == null) {
                        answer("Не нашла заметку про «${command.query}».")
                    } else {
                        noteStore.delete(found.id)
                        noteRevision++
                        answer("Убрала: ${found.text}.")
                    }
                }

                NoteCommand.ClearDone -> {
                    noteStore.deleteDone()
                    noteRevision++
                    answer("Выполненные заметки убрала.")
                }

                NoteCommand.ClearAll -> {
                    noteStore.deleteAll()
                    noteRevision++
                    answer("Заметки очистила.")
                }
            }
            return true
        }

        // ---------- Напоминания, будильники и таймеры ----------
        val wantsReminderList = body == "напоминания" || body == "мои напоминания" ||
            body.contains("покажи напоминания") || body.contains("какие напоминания") ||
            body.contains("список напоминаний") || body.contains("что мне напомнить") ||
            body.contains("что напоминать") || body.contains("что у меня по напоминаниям")
        if (wantsReminderList) {
            replyAction(raw) { reminderSummary() }
            return true
        }

        Regex("^(отмени|удали|убери)\\s+(все\\s+)?напоминани\\p{L}*\\s*(?:про|об|о)?\\s*(.*)$")
            .find(body)?.let { match ->
                val all = match.groupValues[2].isNotBlank()
                val query = match.groupValues[3].trim()
                val store = ReminderStore(getApplication())
                when {
                    all -> {
                        store.all().forEach { ReminderScheduler.cancel(getApplication(), it.id) }
                        store.deleteAll()
                        reminderRevision++
                        answer("Убрала все напоминания.")
                    }
                    query.isBlank() -> {
                        val list = store.upcoming()
                        if (list.isEmpty()) {
                            answer("Напоминаний нет.")
                        } else {
                            val names = list.take(4).joinToString("; ") { it.text }
                            answer("Какое убрать? Есть: $names.")
                        }
                    }
                    else -> {
                        val list = store.all()
                        val found = list.firstOrNull {
                            val text = it.text.lowercase(Locale.ROOT)
                            text.contains(query) || query.contains(text)
                        }
                        if (found == null) {
                            answer("Не нашла напоминание про «$query».")
                        } else {
                            ReminderScheduler.cancel(getApplication(), found.id)
                            store.delete(found.id)
                            reminderRevision++
                            answer("Убрала: ${found.text}.")
                        }
                    }
                }
                return true
            }

        // Часы разбирает отдельный чистый класс: его поведение покрыто тестами,
        // а здесь только выполнение и честный ответ по факту.
        when (val command = ClockCommands.parse(body)) {
            is ClockCommand.Timer -> {
                when (
                    val result = PhoneClock.setTimer(
                        getApplication(),
                        command.seconds,
                        "Rose",
                    )
                ) {
                    PhoneClock.Result.Ok -> {
                        CrashLog.write("cmd", "timer ${command.seconds}s | $cmd")
                        val size = TimeParser.durationText(command.seconds)
                        act(
                            fact = "таймер на $size поставлен",
                            fallbacks = listOf(
                                "Тикает: $size.",
                                "Поставила на $size.",
                                "$size пошли. Не прощёлкай.",
                                "Таймер на $size пошёл.",
                                "Отсчитываю $size.",
                                "$size. Время пошло.",
                            ),
                            card = ActionCard(
                                type = "timer",
                                label = "Таймер $size",
                                target = "clock",
                            ),
                        )
                    }

                    PhoneClock.Result.NoClockApp -> act(
                        fact = "на телефоне нет часов, которые умеют таймеры, поставить не вышло",
                        fallback = "На телефоне нет часов, таймер не поставить.",
                    )

                    PhoneClock.Result.Blocked -> act(
                        fact = "Android не дал открыть часы из фона, таймер не поставлен",
                        fallback = "Не дала система открыть часы из фона. Открой Rose и повтори.",
                    )

                    PhoneClock.Result.Denied -> act(
                        fact = "телефон не разрешил поставить таймер в часах",
                        fallback = "Телефон не разрешил таймер в часах.",
                    )

                    is PhoneClock.Result.Failed -> act(
                        fact = "часы ответили ошибкой ${result.reason}, таймер не поставлен",
                        fallback = "Часы не ответили, таймер не поставлен.",
                    )
                }
                return true
            }

            ClockCommand.TimerCancel -> {
                answer("Таймер живёт в часах, оттуда я его не вижу. Гаси там.")
                return true
            }

            is ClockCommand.Alarm -> {
                when (
                    val result = PhoneClock.setAlarm(
                        getApplication(),
                        command.hour,
                        command.minute,
                        "Rose",
                    )
                ) {
                    PhoneClock.Result.Ok -> {
                        CrashLog.write("cmd", "alarm ${command.hour}:${command.minute} | $cmd")
                        val at = TimeParser.clockText(
                            ClockTime(command.hour, command.minute),
                        )
                        act(
                            fact = "будильник на $at поставлен",
                            fallbacks = listOf(
                                "Разбужу в $at.",
                                "На $at. Попробуй не проспать.",
                                "Будильник на $at стоит.",
                                "$at — подъём.",
                                "В $at растолкаю.",
                                "Ставлю на $at. Слышала, как ты спишь.",
                            ),
                            card = ActionCard(
                                type = "alarm",
                                label = "Будильник на $at",
                                target = "clock",
                            ),
                        )
                    }

                    PhoneClock.Result.NoClockApp -> act(
                        fact = "на телефоне нет часов, которые умеют будильники, поставить не вышло",
                        fallback = "На телефоне нет часов, будильник не поставить.",
                    )

                    PhoneClock.Result.Blocked -> act(
                        fact = "Android не дал открыть часы из фона, будильник не поставлен",
                        fallback = "Не дала система открыть часы из фона. Открой Rose и повтори.",
                    )

                    PhoneClock.Result.Denied -> act(
                        fact = "телефон не разрешил поставить будильник в часах",
                        fallback = "Телефон не разрешил будильник в часах.",
                    )

                    is PhoneClock.Result.Failed -> act(
                        fact = "часы ответили ошибкой ${result.reason}, будильник не поставлен",
                        fallback = "Часы не ответили, будильник не поставлен.",
                    )
                }
                return true
            }

            ClockCommand.AlarmCancel -> {
                answer("Будильники я вижу только через часы. Хочешь, открою их?")
                return true
            }

            is ClockCommand.MissingTime -> {
                CrashLog.write("cmd", "clock: время не разобрано | $cmd")
                pendingClockKind = command.kind
                pendingClockAt = System.currentTimeMillis()
                val variants = if (command.kind == ClockCommand.Kind.TIMER) {
                    listOf("На сколько?", "Сколько отмерять?", "Сколько?")
                } else {
                    listOf("Во сколько?", "На какое время?", "Когда будить?")
                }
                answer(variants[(System.currentTimeMillis() / 1000 % variants.size).toInt()])
                return true
            }

            ClockCommand.None -> Unit
        }

        val reminderLike = Regex(
            "(^|\\s)(напомни|напомните|напомнить|напоминание|напоминания)(\\s|$|[,:.!?])",
        ).containsMatchIn(body) ||
            body.startsWith("поставь напоминание") || body.startsWith("создай напоминание")
        if (reminderLike) {
            val parsed = TimeParser.parseReminder(cmd)
            if (parsed == null) {
                CrashLog.write("cmd", "reminder: время не разобрано | $cmd")
                answer("Когда напомнить? Скажи время.")
            } else {
                val store = ReminderStore(getApplication())
                val id = store.insert(
                    Reminder(text = parsed.task, at = parsed.at, repeat = parsed.repeat),
                )
                store.byId(id)?.let { ReminderScheduler.schedule(getApplication(), it, store) }
                reminderRevision++
                CrashLog.write("cmd", "reminder ${parsed.task} @ ${parsed.at} | $cmd")
                val whenText = TimeParser.describe(parsed.at, parsed.repeat)
                act(
                    fact = "напоминание создано: $whenText, «${parsed.task}»",
                    fallbacks = listOf(
                        "Напомню $whenText: ${parsed.task}.",
                        "${parsed.task} — напомню $whenText.",
                        "$whenText напомню про ${parsed.task}.",
                        "Запомнила. $whenText скажу про ${parsed.task}.",
                        "Напомню $whenText, не отвертишься: ${parsed.task}.",
                    ),
                    card = ActionCard(
                        type = "reminder",
                        label = "Напоминание: ${parsed.task.take(40)}",
                        target = "reminders",
                    ),
                )
            }
            return true
        }

        // ---------- Обход сообщений и расписание ----------
        val scenarioStore = ScenarioStore(getApplication())
        val business = runCatching { scenarioStore.ensureSeeded() }.getOrNull()

        parseWatchSchedule(body)?.let { schedule ->
            if (business == null) {
                answer("Не смогла завести сценарий обхода.")
            } else {
                val start = schedule.start ?: business.windowStart
                val end = schedule.end ?: business.windowEnd
                scenarioStore.setSchedule(business.id, schedule.interval, start, end)
                scenarioStore.setEnabled(business.id, true)
                scenarioStore.byId(business.id)?.let {
                    ScenarioScheduler.schedule(getApplication(), it, scenarioStore)
                }
                scenarioRevision++
                val where = if (end <= start) {
                    "круглосуточно"
                } else {
                    "с ${Scenario.formatMinutes(start)} до ${Scenario.formatMinutes(end)}"
                }
                answer(
                    "Поняла: обход каждые ${Scenario.intervalText(schedule.interval)}, $where.",
                )
            }
            return true
        }

        if (isWatchNowCommand(body)) {
            if (business == null) {
                answer("Не смогла завести сценарий обхода.")
            } else {
                runWatchNow(raw, business, scenarioStore)
            }
            return true
        }

        if (body.contains("выключи обход") || body.contains("отключи обход") ||
            body.contains("останови обход")
        ) {
            if (business == null) {
                answer("Обхода пока нет.")
            } else {
                scenarioStore.setEnabled(business.id, false)
                ScenarioScheduler.cancel(getApplication(), business.id)
                scenarioRevision++
                answer("Обход выключила. Включу, когда скажешь.")
            }
            return true
        }

        if (body.contains("включи обход") || body.contains("включи проверку сообщений")) {
            if (business == null) {
                answer("Не смогла завести сценарий обхода.")
            } else {
                scenarioStore.setEnabled(business.id, true)
                scenarioStore.byId(business.id)?.let {
                    ScenarioScheduler.schedule(getApplication(), it, scenarioStore)
                }
                scenarioRevision++
                answer(
                    "Обход включён, каждые ${business.intervalLabel()}, ${business.windowLabel()}.",
                )
            }
            return true
        }

        if (body.contains("полный обход") || body.contains("полный проход")) {
            if (business == null) {
                answer("Не смогла завести сценарий обхода.")
            } else {
                val enable = !body.contains("выключи") && !body.contains("отключи")
                scenarioStore.setDeepPass(business.id, enable)
                if (business.enabled) {
                    scenarioStore.byId(business.id)?.let {
                        ScenarioScheduler.schedule(getApplication(), it, scenarioStore)
                    }
                }
                scenarioRevision++
                answer(
                    if (enable) {
                        "Полный проход включён. Он идёт только когда телефон разблокирован " +
                            "и тратит лимит."
                    } else {
                        "Полный проход выключен. Обход смотрит только уведомления."
                    },
                )
            }
            return true
        }

        if (body.contains("кто молчит") || body.contains("кто ответил") ||
            body.contains("что по обходу") || body.contains("статус обхода") ||
            body.contains("покажи обход")
        ) {
            replyAction(raw) { watchStatusText(business) }
            return true
        }

        val openRequest = parseOpenRequest(body)
        val chain = parseChain(body)
        val agentTask = agentTask(body)

        return when {
            cmd.contains("собери партию") || cmd.contains("соберите партию") -> {
                try {
                    ContextCompat.startForegroundService(
                        getApplication(),
                        Intent(getApplication(), BatchService::class.java)
                            .putExtra("channel", "wa"),
                    )
                    answer("Собираю партию, вернусь в чат.")
                } catch (e: Exception) {
                    answer("Не смогла запустить сборку партии: ${e.message ?: "ошибка"}.")
                }
                true
            }

            cmd.contains("второй заход") &&
                (cmd.contains("включи") || cmd.contains("выключи") || cmd.contains("отключи")) -> {
                val enable = !cmd.contains("выключи") && !cmd.contains("отключи")
                updateSettings { it.copy(followUpAuto = enable) }
                FollowUpScheduler.ensureScheduled(getApplication())
                answer(
                    if (enable) {
                        "Второй заход включён: в 18:30 соберу черновики в «Ждут решения»."
                    } else {
                        "Второй заход выключила. Список молчунов остаётся в «Отчётах»."
                    },
                )
                true
            }

            cmd.contains("собери второй заход") || cmd.contains("сделай второй заход") -> {
                try {
                    ContextCompat.startForegroundService(
                        getApplication(),
                        Intent(getApplication(), FollowUpService::class.java)
                            .putExtra("manual", true),
                    )
                    answer("Собираю второй заход, вернусь в чат.")
                } catch (e: Exception) {
                    answer("Не смогла запустить второй заход: ${e.message ?: "ошибка"}.")
                }
                true
            }

            cmd.contains("кому пора писать") || cmd.contains("кому писать") -> {
                val followUps = runCatching { SalesRepository(getApplication()).followUps() }
                    .getOrDefault(emptyList())
                val names = followUps.take(5).joinToString(", ") { it.lead.name }
                answer(if (names.isBlank()) "Вторых заходов пока нет." else "Пора писать: $names.")
                true
            }

            cmd.contains("сколько лидов") -> {
                val counts = runCatching { SalesRepository(getApplication()).counts() }
                    .getOrNull()
                if (counts == null) {
                    answer("Не смогла посчитать базу.")
                } else {
                    answer(
                        "В базе ${counts.total} лидов. Свободных ${counts.free}, " +
                            "ответили ${counts.replied}, ждут решения ${counts.pendingApprovals}.",
                    )
                }
                true
            }

            cmd.contains("включи") && cmd.contains("роуз") -> {
                setWakeEnabled(true)
                answer("Включаю. Скажи «Роуз», когда понадоблюсь.")
                true
            }

            cmd.contains("выключи") && cmd.contains("роуз") -> {
                setWakeEnabled(false)
                answer("Выключила. Позовёшь, когда включишь снова.")
                true
            }

            cmd.contains("проверь вк") || cmd.contains("прочитай вк") ||
                cmd.contains("что в вк") || cmd.contains("проверь вконтакте") -> {
                eyesAction(raw) { checkMessenger(RoseApp.VK) }
                true
            }

            cmd.contains("проверь ватсап") || cmd.contains("проверь вотсап") ||
                cmd.contains("проверь вацап") || cmd.contains("прочитай ватсап") ||
                cmd.contains("что в ватсапе") -> {
                eyesAction(raw) { checkMessenger(RoseApp.WHATSAPP) }
                true
            }

            cmd.contains("уведомлен") -> {
                val app = RoseApp.byAlias(body)
                eyesAction(raw) { notificationsAnswer(app) }
                true
            }

            cmd.contains("прочитай экран") || cmd.contains("что на экране") ||
                cmd.contains("глянь на экран") ||
                body == "прочитай" || body == "прочитай новые" ||
                body == "что нового" -> {
                eyesAction(raw) { readScreenAnswer() }
                true
            }

            cmd.contains("посмотри на экран") || cmd.contains("сними экран") ||
                cmd.contains("скриншот") || cmd.contains("что видно на экране") -> {
                eyesAction(raw) { describeScreenshot() }
                true
            }

            body.startsWith("код ") || body.startsWith("код:") ||
                (body.startsWith("задача ") && !body.startsWith("задача на телефоне")) ||
                body.startsWith("сделай в коде ") -> {
                val task = when {
                    body.startsWith("код:") -> raw.trim().substringAfter("код:").trim()
                    body.startsWith("код ") -> raw.trim().substringAfter("код ").trim()
                    body.startsWith("задача ") -> raw.trim().substringAfter("задача ").trim()
                    else -> raw.trim().substringAfter("сделай в коде ").trim()
                }
                if (task.isBlank()) {
                    answer("Какую задачу решить?")
                } else {
                    runCodeAgent(raw, task)
                }
                true
            }

            cmd.contains("статус сборки") || cmd.contains("что со сборкой") ||
                cmd.contains("сборка готова") -> {
                codeStatus(raw)
                true
            }

            cmd.contains("собери апк") || cmd.contains("собери приложение") ||
                cmd.contains("запусти сборку") || cmd.contains("собери apk") -> {
                startBuild(raw)
                true
            }

            cmd.contains("установи апк") || cmd.contains("обнови приложение") ||
                cmd.contains("поставь апк") -> {
                installApk(raw)
                true
            }

            // Вопросы про возможности — обычный разговор: возможности описаны
            // в системном промпте, ответ формулирует сама Rose. Заготовленный
            // текст-шпаргалка звучал как инструкция, а не как человек.

            cmd.contains("покажи приложения") || cmd.contains("какие приложения") ||
                cmd.contains("список приложений") || cmd.contains("что установлено") -> {
                replyAction(raw) { listApps() }
                true
            }

            agentTask != null -> {
                when {
                    agentTask.isBlank() ->
                        answer("Что сделать на телефоне?")

                    else -> {
                        val steps = parseChain(agentTask)
                        if (steps != null) runChain(raw, steps) else runPhoneAgent(raw, agentTask)
                    }
                }
                true
            }

            chain != null -> {
                runChain(raw, chain)
                true
            }

            // «Открой X и сделай что-то сложное» или «пролистай и нажми»:
            // вторую половину не теряем, отдаём агенту. Но только если это
            // правда просьба: любая живая фраза с запятой или «и» раньше
            // улетала агенту и он лез в экран вместо разговора.
            splitChain(body).size > 1 &&
                settings.smartCommands && IntentRouter.looksLikeAction(body) -> {
                // Не отдаём агенту сразу: пусть роутер скажет, приказ это или
                // просто «посмотри, какая погода». Chat уйдёт в обычный разговор.
                routeIntent(raw)
                true
            }

            openRequest != null -> {
                openAppCommand(raw, openRequest.target, openRequest.read)
                true
            }

            body.startsWith("нажми ") -> {
                val target = body.removePrefix("нажми ").trim().removePrefix("на ").trim()
                if (DangerousActions.isDangerous(target)) {
                    askConfirm(
                        raw,
                        { RoseEyes.tap(target) },
                        "Нажать «$target»? Скажи «да» или «нет».",
                    )
                } else {
                    eyesAction(raw) { RoseEyes.tap(target) }
                }
                true
            }

            body.startsWith("напиши в поле ") -> {
                val text = raw.trim().substringAfter("напиши в поле").trim()
                eyesAction(raw) { RoseEyes.type(text) }
                true
            }

            body.startsWith("введи ") || body.startsWith("напечатай ") -> {
                val text = raw.trim().substringAfter(' ').trim()
                eyesAction(raw) { RoseEyes.type(text) }
                true
            }

            body == "отправь" || body == "отправь сообщение" -> {
                askConfirm(
                    raw,
                    { RoseEyes.send() },
                    "Отправить? Скажи «да» или «нет».",
                )
                true
            }

            // «Лист» без уточнения ловит «листья» и «листик» в обычной речи.
            // Оставляем только явные просьбы листать.
            SCROLL_WORDS.any { body.contains(it) } -> {
                val down = !body.contains("вверх")
                val count = parseCount(body)
                eyesAction(raw) { scrollNarrated(down, count) }
                true
            }

            body == "назад" || body == "вернись назад" -> {
                eyesAction(raw) { RoseEyes.back() }
                true
            }

            body == "автопилот" || body == "включи автопилот" ||
                body == "автопилот включись" -> {
                answer("Диктуй задачу, и я пойду по шагам.")
                true
            }

            // Одно название без глагола: «MargyT», «камера», «тикток».
            isBareApp(body) -> {
                openAppCommand(raw, body, false)
                true
            }

            else -> false
        }
    }

    /** Приложение назвали одним словом, без «открой». */
    private fun isBareApp(body: String): Boolean {
        // «ро» из хвоста «Розы» не должно открывать «Роблокс». Команда без
        // глагола принимается только от четырёх букв: «ютуб», «телеграм».
        if (body.length < 4 || body.split(' ').size > 4) return false
        if (store.aliasFor(body) != null) return true
        return InstalledApps.strongMatch(getApplication(), body) != null
    }

    private data class OpenRequest(val target: String, val read: Boolean)

    /** Глаголы, после которых идёт название приложения. */
    private fun parseOpenRequest(body: String): OpenRequest? {
        val verbs = listOf(
            "открой " to false,
            "откройте " to false,
            "зайди в " to false,
            "зайди " to false,
            "запусти " to false,
            "запустите " to false,
            "перейди в " to false,
            "посмотри в " to true,
            "посмотри " to true,
            "что нового в " to true,
            "включи приложение " to false,
        )
        for ((verb, forceRead) in verbs) {
            if (!body.startsWith(verb)) continue
            val rest = body.removePrefix(verb).trim()
            if (rest.isBlank()) return null
            val target = rest.substringBefore(" и ").trim()
            val read = forceRead || listOf(
                "прочит", "проверь", "посмотри", "что нового", "уведом", "есть ли",
            ).any { rest.contains(it) }
            return OpenRequest(target, read)
        }
        return null
    }

    /** «Пролистай 10»: повторяем свайп с паузой, чтобы лента успела подгрузиться. */
    private suspend fun scrollMany(down: Boolean, count: Int): String {
        val total = count.coerceIn(1, 30)
        var last = ""
        repeat(total) { index ->
            last = RoseEyes.scroll(down)
            if (index < total - 1) delay(650)
        }
        return if (total == 1) last else "Пролистала $total раз. $last"
    }

    /**
     * Свайпы с проверкой и озвучкой: после каждого смотрим, изменился ли экран,
     * и просим зрение сказать одну фразу. Если экран не меняется, честно
     * говорим, что пролистать не вышло.
     */
    private suspend fun scrollNarrated(down: Boolean, count: Int): String {
        val total = count.coerceIn(1, 50)
        var last = ""
        for (index in 1..total) {
            val before = RoseEyes.read()?.text()
            var changed = false
            for (attempt in 0 until 2) {
                val result = RoseEyes.scroll(down)
                if (result == RoseEyes.NO_ACCESS || result == RoseEyes.BROKEN) return result
                delay(1200)
                val now = RoseEyes.read()?.text()
                if (before == null) {
                    changed = true
                    break
                }
                if (now != null && now != before) {
                    changed = true
                    break
                }
            }
            if (!changed) {
                speakAndWait("Не смогла пролистать ${index}-е видео.")
                return "Не смогла пролистать дальше."
            }
            last = "Пролистнула $index."
            narrateStep("Пролистнула $index-е видео")
        }
        return last.ifBlank { "Пролистала $total." }
    }

    /** Озвучить шаг и, если включено зрение, коротко прокомментировать экран. */
    private suspend fun narrateStep(action: String) {
        if (!settings.narrateSteps) return
        val live = settings.liveVision && !isPrivateScreen()
        val line = if (live) {
            ScreenNarrator(getApplication(), settings, client, goSessionId).look(action)
        } else {
            action
        }
        narration = line
        speakAndWait(line)
        narration = ""
    }

    /** Банки, платежи и неизвестные экраны не отправляем зрению. */
    private suspend fun isPrivateScreen(): Boolean {
        val pkg = RoseEyes.currentPackage().orEmpty()
        return pkg.isBlank() || DangerousActions.isDangerousPackage(pkg)
    }

    /** Сказать и дождаться, пока договорит: иначе следующая фраза оборвёт. */
    private suspend fun speakAndWait(text: String) {
        if (text.isBlank()) return
        status = RoseStatus.SPEAKING
        val finished = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine { cont ->
                Voice.speak(
                    getApplication(),
                    settings,
                    text,
                    done = { if (cont.isActive) cont.resume(Unit) },
                )
            }
        }
        if (finished == null) {
            CrashLog.write("voice", "narration timeout, stop")
            Voice.stop()
        }
        if (status == RoseStatus.SPEAKING) status = RoseStatus.THINKING
    }

    private fun parseCount(text: String): Int {
        Regex("\\d+").find(text)?.value?.toIntOrNull()?.let { return it }
        val words = mapOf(
            "один" to 1, "одну" to 1, "два" to 2, "две" to 2, "три" to 3,
            "четыре" to 4, "пять" to 5, "шесть" to 6, "семь" to 7,
            "восемь" to 8, "девять" to 9, "десять" to 10,
            "двадцать" to 20, "тридцать" to 30,
        )
        val tokens = text.split(' ', ',', '.', '!', '?').filter { it.isNotBlank() }
        words.entries.firstOrNull { (word, _) -> word in tokens }?.let { return it.value }
        return 1
    }

    private fun openAppCommand(raw: String, query: String, read: Boolean) {
        eyesAction(raw, requireEyes = read) { openAndMaybeRead(query, read) }
    }

    /** Запрос подтверждения на опасное действие с привязкой ко времени и экрану. */
    private fun askConfirm(raw: String, action: suspend () -> String, question: String) {
        pendingSend = action
        pendingSendAt = System.currentTimeMillis()
        pendingSendPackage = null
        viewModelScope.launch { pendingSendPackage = RoseEyes.currentPackage() }
        answerTo(raw, question)
    }

    private fun stripMarkdown(text: String): String {
        var clean = text
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            .replace(Regex("__([^_]+)__"), "$1")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("(?m)^#{1,6}\\s*"), "")
            .replace(Regex("(?m)^\\s*[-*]\\s+"), "• ")
            .replace("*", "")
        clean = clean.replace(Regex("\\n{3,}"), "\n\n").trim()
        return clean
    }

    /** Чистим разметку и английский отказ читать картинку. */
    private fun cleanReply(text: String): String {
        // Вызов инструмента не должен дойти ни до ленты, ни до озвучки.
        val stripped = com.rose.assistant.api.ReplyCleaner.clean(text)
        if (stripped.isBlank() && com.rose.assistant.api.ReplyCleaner.hadCall(text)) {
            return "Тут пришёл вызов инструмента, а не ответ. Скажи словами, чего хочешь."
        }
        val clean = ActionStyle.feminize(stripMarkdown(stripped))
        val lower = clean.lowercase(Locale.ROOT)
        if (clean.length < 300 && IMAGE_JUNK.any { lower.contains(it) }) {
            return "Эта модель не видит картинки. Выбери в настройках модель с пометкой " +
                "«видит фото» или напиши без фото."
        }
        return clean
    }

    /** Модель забыла про руки и говорит «я не умею открывать приложения». */
    private fun looksLikeDenial(text: String): Boolean =
        text.length < 400 && DENIALS.any { text.lowercase(Locale.ROOT).contains(it) }

    private data class ChainStep(
        val kind: String,
        val value: String = "",
        val count: Int = 1,
        val down: Boolean = true,
    )

    /** «Открой тикток, пролистай 10, нажми лайк» → список шагов. */
    private fun splitChain(body: String): List<String> {
        val marked = body
            .replace(" потом ", " | ")
            .replace(" затем ", " | ")
            .replace(Regex("\\s*,\\s*"), " | ")
        return marked.split(" | ")
            .flatMap { it.split(Regex("\\s+и\\s+")) }
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    private fun parseChain(body: String): List<ChainStep>? {
        val parts = splitChain(body)
        if (parts.size < 2) return null
        val first = parseOpenRequest(parts.first()) ?: return null
        val steps = ArrayList<ChainStep>()
        steps += ChainStep("open", first.target)
        if (first.read) steps += ChainStep("read")
        for (segment in parts.drop(1)) {
            steps += parseChainStep(segment) ?: return null
        }
        return steps
    }

    private fun parseChainStep(segment: String): ChainStep? {
        val s = segment.trim()
        return when {
            s.contains("лист") || s.contains("пролист") ||
                s.contains("прокрут") || s.contains("скролл") ||
                s.contains("свайп") || s.contains("скип") ->
                ChainStep("scroll", count = parseCount(s), down = !s.contains("вверх"))

            s.startsWith("нажми ") ->
                ChainStep("tap", s.removePrefix("нажми ").trim().removePrefix("на ").trim())

            s.startsWith("напиши ") || s.startsWith("введи ") ||
                s.startsWith("напечатай ") ->
                ChainStep("type", s.substringAfter(' ').trim())

            s == "назад" || s.contains("вернись назад") -> ChainStep("back")

            s.contains("прочитай") || s.contains("посмотри") ||
                s.contains("что нового") || s.contains("уведы") ||
                s.contains("уведомлен") -> ChainStep("read")

            s.contains("отправь") -> ChainStep("send")
            s.contains("подожди") -> ChainStep("wait")
            else -> null
        }
    }

    private fun runChain(raw: String, steps: List<ChainStep>) {
        val needsEyes = steps.any { it.kind != "open" && it.kind != "wait" }
        eyesAction(raw, requireEyes = needsEyes) { executeChain(steps) }
    }

    private suspend fun executeChain(steps: List<ChainStep>): String {
        taskActive = true
        taskStep = 0
        taskMax = steps.size
        try {
            return executeChainSteps(steps)
        } finally {
            taskActive = false
            taskStep = 0
            taskMax = 0
        }
    }

    private suspend fun executeChainSteps(steps: List<ChainStep>): String {
        val done = ArrayList<String>()
        var read: String? = null
        for ((index, step) in steps.withIndex()) {
            taskStep = index + 1
            when (step.kind) {
                "open" -> {
                    val result = openAndMaybeRead(step.value, false)
                    if (result.startsWith("Не нашла") || result.startsWith("Не смогла")) {
                        return result
                    }
                    done += result
                    delay(1800)
                    narrateStep(result)
                }

                "scroll" -> {
                    done += scrollNarrated(step.down, step.count)
                }

                "tap" -> {
                    val result = RoseEyes.tap(step.value)
                    done += result
                    if (result.contains("не нашла") || result.contains("не нажимается")) {
                        return result
                    }
                    delay(700)
                    narrateStep(result)
                }

                "type" -> {
                    val result = RoseEyes.type(step.value)
                    done += result
                    delay(500)
                    narrateStep(result)
                }

                "back" -> {
                    val result = RoseEyes.back()
                    done += result
                    delay(700)
                    narrateStep(result)
                }

                "read" -> {
                    read = readScreenAnswer()
                }

                "wait" -> delay(1200)
                "send" -> return "Дошла до отправки. Скажи «отправь», и я спрошу подтверждение."
            }
        }
        return read ?: "Готово."
    }

    // ---------- Обход: команды и отчёты ----------

    private data class WatchSchedule(
        val interval: Int,
        val start: Int?,
        val end: Int?,
    )

    /** «Проверяй каждые 30 минут с 9 до 22» и «каждые 2 часа круглосуточно». */
    private fun parseWatchSchedule(body: String): WatchSchedule? {
        val text = body.replace('ё', 'е')
        val interval = when {
            Regex("кажд(ые|ый)\\s+полчаса").containsMatchIn(text) -> 30

            else -> {
                val minutes = Regex("кажд(ые|ую|ый)\\s+(\\d+)\\s*мин").find(text)
                val hours = Regex("кажд(ые|ый)\\s+(\\d+)\\s*час").find(text)
                val hourWord = Regex("кажд(ый|ые)\\s+час(?![а-яёa-z0-9])").containsMatchIn(text)
                when {
                    minutes != null -> minutes.groupValues[2].toIntOrNull()
                    hours != null -> hours.groupValues[2].toIntOrNull()?.times(60)
                    hourWord -> 60
                    else -> null
                }
            }
        } ?: return null

        val window = Regex(
            "с\\s*(\\d{1,2})(?:[:.](\\d{2}))?\\s*до\\s*(\\d{1,2})(?:[:.](\\d{2}))?",
        ).find(text)
        val allDay = text.contains("круглосуточно")
        val start = when {
            allDay -> 0
            window != null -> {
                val h = window.groupValues[1].toIntOrNull() ?: return null
                val m = window.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
                if (h !in 0..24 || m !in 0..59) return null
                h * 60 + m
            }

            else -> null
        }
        val end = when {
            allDay -> 24 * 60
            window != null -> {
                val h = window.groupValues[3].toIntOrNull() ?: return null
                val m = window.groupValues[4].takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
                if (h !in 0..24 || m !in 0..59) return null
                h * 60 + m
            }

            else -> null
        }
        return WatchSchedule(interval.coerceIn(5, 24 * 60), start, end)
    }

    private fun isWatchNowCommand(body: String): Boolean {
        if (body == "чек" || body == "обход") return true
        if (body.startsWith("запусти обход") || body.startsWith("сделай обход")) return true
        if (body == "проверь сообщения" || body == "проверь уведомления") return true
        if (body.contains("проверь деловые")) return true
        return false
    }

    /** Ручной «чек»: карточка отчёта в ленте, как у планового обхода. */
    private fun runWatchNow(raw: String, scenario: Scenario, store: ScenarioStore) {
        eyesJob?.cancel()
        eyesJob = viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = raw) }
            appendMessage(userRow)
            status = RoseStatus.THINKING
            val report = runCatching {
                withContext(Dispatchers.IO) {
                    ScenarioRunner(getApplication()).buildReport(scenario)
                }
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }
            if (report == null) {
                val row = withContext(Dispatchers.IO) {
                    chat.insert(fromUser = false, text = "Не смогла собрать обход. Попробуй ещё раз.")
                }
                appendMessage(row)
                status = RoseStatus.IDLE
                return@launch
            }
            val roseRow = withContext(Dispatchers.IO) {
                chat.insert(
                    fromUser = false,
                    text = report.text(),
                    kind = "report",
                    payload = report.payload(),
                )
            }
            appendMessage(roseRow)
            store.markRun(scenario.id, report.until, "manual", report.short())
            scenarioRevision++
            speak(report.voice())
        }
    }

    private suspend fun watchStatusText(scenario: Scenario?): String {
        if (scenario == null) return "Сценариев пока нет."
        val report = runCatching {
            withContext(Dispatchers.IO) {
                ScenarioRunner(getApplication()).buildReport(scenario)
            }
        }.getOrNull()
        return buildString {
            append("Обход ")
            append(if (scenario.enabled) "включён" else "выключен")
            append(", каждые ")
            append(scenario.intervalLabel())
            append(", ")
            append(scenario.windowLabel())
            append(".")
            scenario.nextRunAt?.let {
                append(" Следующий в ${Scenario.formatTime(it)}.")
            }
            scenario.lastRunAt?.let {
                append(" Прошлый был в ${Scenario.formatTime(it)}.")
            }
            if (report != null) {
                if (report.events.isNotEmpty()) {
                    append("\nПисали: ")
                    append(report.events.take(6).joinToString(", ") { it.who })
                    append(".")
                } else {
                    append("\nНовых сообщений с прошлого обхода нет.")
                }
                if (report.waiting.isNotEmpty()) {
                    append("\nЖдут ответа: ")
                    append(report.waiting.joinToString(", "))
                    append(".")
                }
                if (report.silent.isNotEmpty()) {
                    append("\nМолчат после нашего сообщения: ")
                    append(report.silent.joinToString(", "))
                    append(".")
                }
            }
            if (scenario.deepPass) {
                append("\nПолный проход по экрану включён.")
            }
        }
    }

    /** Явные команды для агента: «сделай на телефоне …», «автопилот …». */
    private fun agentTask(body: String): String? {
        val triggers = listOf(
            "сделай на телефоне", "выполни на телефоне", "задача на телефоне",
            "сделай в телефоне", "агент:", "автопилот:", "автопилот ",
        )
        for (trigger in triggers) {
            if (body.startsWith(trigger)) {
                val task = body.removePrefix(trigger).trim().trimStart(':').trim()
                if (trigger.startsWith("автопилот") || trigger.startsWith("агент")) {
                    if (task.lowercase(Locale.ROOT) in AUTOPILOT_EMPTY) return null
                }
                return task
            }
        }
        return null
    }

    /** Агент по телефону: читает экран, делает шаг, повторяет. */
    private fun runPhoneAgent(raw: String, task: String) {
        val app = getApplication<Application>()
        // Без глаз агент делает четыре пустых шага и врёт «не получилось».
        // Лучше сразу сказать правду, что именно не так с доступностью.
        RoseEyes.problemText(app)?.let { problem ->
            answerTo(raw, problem)
            return
        }
        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = raw) }
            appendMessage(userRow)
            status = RoseStatus.THINKING
            val text = taskSection(settings.agentMaxSteps.coerceAtLeast(0)) {
                runCatching {
                    RoseAgent(app, settings, client, goSessionId, settings.agentMaxSteps)
                        .run(
                            task = task,
                            onProgress = { step -> banner = step },
                            onStepDone = { action -> narrateStep(action) },
                            onCounter = { step, max ->
                                taskStep = step
                                taskMax = max
                            },
                        )
                }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    CrashLog.write("agent", "телефон: $error")
                    "Не получилось: ${error.message ?: error.javaClass.simpleName}."
                }
            }
            banner = null
            val clean = stripMarkdown(text)
            // Агент остановился перед «Отправить» и спрашивает подтверждения.
            // Запоминаем это, чтобы «да» действительно отправило, а не ушло в чат.
            val askingSend = wantsSendConfirmation(clean)
            if (askingSend) {
                pendingSend = { RoseEyes.send() }
                pendingSendAt = System.currentTimeMillis()
                pendingSendPackage = null
                viewModelScope.launch { pendingSendPackage = RoseEyes.currentPackage() }
            }
            val shown = if (askingSend && !clean.contains("скажи", ignoreCase = true)) {
                "$clean Скажи «да» или «нет»."
            } else {
                clean
            }
            val roseRow = withContext(Dispatchers.IO) {
                chat.insert(fromUser = false, text = shown)
            }
            appendMessage(roseRow)
            speak(shown)
        }
    }

    /**
     * Агент дошёл до кнопки отправки и просит подтверждения. Только в этом
     * случае «да» отправляет: на оплату и удаление мы его так не подписываем.
     */
    private fun wantsSendConfirmation(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        if (!lower.contains("отправ")) return false
        return lower.contains("подтверд") ||
            lower.contains("нажать") ||
            lower.contains("нажми") ||
            lower.trimEnd().endsWith("?")
    }

    /** «Стоп» работает всегда, даже когда Rose думает или уже лезет в экран. */
    private fun isStop(text: String): Boolean {
        val clean = text.trim().lowercase(Locale.ROOT).trim('!', '.', ',', ' ')
        return clean in setOf("стоп", "стой", "остановись", "замри", "хватит")
    }

    private fun stopEverything() {
        eyesJob?.cancel()
        eyesJob = null
        replyJob?.cancel()
        replyJob = null
        pendingSend = null
        pendingSendAt = 0L
        pendingSendPackage = null
        directDictation = false
        sendAfterStop = false
        if (offlineActive) offline().cancel() else speech.cancel()
        narration = ""
        banner = null
        taskActive = false
        taskStep = 0
        taskMax = 0
        Voice.stop()
        partial = ""
        status = RoseStatus.IDLE
    }

    /** Вайбкодинг: модель правит репозиторий по шагам, мы показываем прогресс. */
    private fun runCodeAgent(raw: String, task: String) {
        val app = getApplication<Application>()
        replyJob = viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = raw) }
            appendMessage(userRow)
            status = RoseStatus.THINKING
            val text = when {
                !settings.isConfigured ->
                    "Сначала заполни настройки API."

                settings.githubToken.isBlank() ->
                    "Для кода нужен токен GitHub: Настройки → «Код на телефоне»."

                else -> taskSection(CodeAgent.MAX_STEPS) {
                    runCatching {
                        CodeAgent(app, settings, client, github, goSessionId)
                            .run(
                                task,
                                onProgress = { step -> banner = step },
                                onCounter = { step, max ->
                                    taskStep = step
                                    taskMax = max
                                },
                            )
                    }.getOrElse { error ->
                        if (error is CancellationException) throw error
                        CrashLog.write("agent", "код: $error")
                        "Не получилось: ${error.message ?: error.javaClass.simpleName}."
                    }
                }
            }
            banner = null
            status = RoseStatus.THINKING
            val shown = stripMarkdown(text)
            val roseRow = withContext(Dispatchers.IO) {
                chat.insert(fromUser = false, text = shown)
            }
            appendMessage(roseRow)
            speak(shown)
        }
    }

    private fun startBuild(raw: String) {
        viewModelScope.launch {
            val text = when {
                settings.githubToken.isBlank() ->
                    "Нужен токен GitHub: Настройки → «Код на телефоне»."

                else -> runCatching {
                    github.dispatchBuild(settings, "android.yml")
                    "Сборка запущена. Скажи, когда проверить статус."
                }.getOrElse { "Не получилось: ${it.message ?: "ошибка"}." }
            }
            answerTo(raw, text)
        }
    }

    private fun codeStatus(raw: String) {
        viewModelScope.launch {
            val text = when {
                settings.githubToken.isBlank() ->
                    "Нужен токен GitHub: Настройки → «Код на телефоне»."

                else -> runCatching {
                    val run = github.latestRun(settings)
                        ?: return@runCatching "Сборок ещё не было, запускать нечего."
                    val base = github.describeRun(run)
                    if (run.status != "completed") {
                        base
                    } else {
                        val artifacts = github.artifacts(settings, run.id)
                            .filterNot { it.expired }
                        if (artifacts.isEmpty()) {
                            "$base Артефактов нет."
                        } else {
                            "$base " + artifacts.joinToString(", ") {
                                "${it.name} (${it.size / 1024 / 1024} МБ)"
                            }
                        }
                    }
                }.getOrElse { "Не получилось: ${it.message ?: "ошибка"}." }
            }
            answerTo(raw, text)
        }
    }

    private fun installApk(raw: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val text = when {
                settings.githubToken.isBlank() ->
                    "Нужен токен GitHub: Настройки → «Код на телефоне»."

                else -> runCatching {
                    val run = github.latestRun(settings)
                        ?: return@runCatching "Сборок ещё не было."
                    if (run.conclusion != "success") {
                        return@runCatching "Последняя сборка не удалась: ${github.describeRun(run)}"
                    }
                    val artifact = github.artifacts(settings, run.id)
                        .firstOrNull { !it.expired }
                        ?: return@runCatching "У сборки нет артефактов."
                    val zip = File(app.cacheDir, "rose-artifact.zip")
                    if (!github.downloadArtifact(settings, artifact.id, zip)) {
                        return@runCatching "Не смогла скачать APK."
                    }
                    val apk = ApkInstaller.unzipApk(app, zip)
                        ?: return@runCatching "В артефакте нет APK."
                    if (ApkInstaller.install(app, apk)) {
                        "Скачала и открыла установщик. Подтверди установку."
                    } else {
                        "APK скачала, но установщик не открылся. Разреши установку из Rose."
                    }
                }.getOrElse { "Не получилось: ${it.message ?: "ошибка"}." }
            }
            answerTo(raw, text)
        }
    }

    /** Ответ в ленту и голосом, с записью реплики человека. */
    private fun answerTo(raw: String, text: String) {
        viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = raw) }
            appendMessage(userRow)
            val roseRow = withContext(Dispatchers.IO) {
                chat.insert(fromUser = false, text = text)
            }
            appendMessage(roseRow)
            speak(text)
        }
    }

    /**
     * Действие уже выполнено (таймер, будильник, напоминание, заметка). Фразу
     * про него Rose говорит сама, чтобы подтверждение не звучало как
     * автоответчик. Если модели нет или она тормозит, остаётся живой запасной
     * вариант, и человек всё равно слышит ответ сразу после паузы.
     */
    private fun sayAction(
        raw: String,
        fact: String,
        fallbacks: List<String>,
        card: ActionCard? = null,
    ) {
        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            status = RoseStatus.THINKING
            val app = getApplication<Application>()
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = raw) }
            appendMessage(userRow)
            // Прошлые формулировки подсказываем модели: она не должна повторяться.
            val recent = ActionStyle.recent(app)
            var failure: String? = null
            val phrased = if (settings.isConfigured) {
                try {
                    client.complete(
                        settings = settings.copy(
                            personality = settings.personality + "\n\n" + ACTION_NOTE +
                                actionRepeatNote(recent),
                        ),
                        history = listOf(ChatMessage(role = "user", content = "Факт: $fact")),
                        sessionId = goSessionId,
                        capabilities = null,
                        maxTokens = 80,
                        timeoutMs = 8_000,
                        temperature = 1.0,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e.javaClass.simpleName
                    null
                }
            } else {
                failure = "нет API"
                null
            }
            val cleaned = phrased?.let { cleanReply(it) }?.trim()
            val reject = when {
                cleaned.isNullOrBlank() -> "пусто"
                cleaned.length > 240 -> "слишком длинно"
                looksLikeDenial(cleaned) -> "похоже на отказ"
                else -> null
            }
            val shown = if (reject == null && cleaned != null) {
                cleaned
            } else {
                val picked = ActionStyle.pick(app, fallbacks)
                // Причина сваливания в запасную фразу должна быть видна в логе,
                // иначе шаблонность снова вернётся молча.
                CrashLog.write(
                    "action",
                    "запасная фраза ($reject, $failure): ${fact.take(60)} → $picked",
                )
                picked
            }
            ActionStyle.remember(app, shown)
            val roseRow = withContext(Dispatchers.IO) { chat.insert(fromUser = false, text = shown) }
            appendMessage(roseRow)
            // След действия: не спрашивает, а показывает, куда оно легло.
            if (card != null) {
                val cardRow = withContext(Dispatchers.IO) {
                    chat.insert(
                        fromUser = false,
                        text = card.label,
                        kind = "action",
                        payload = card.encode(),
                    )
                }
                appendMessage(cardRow)
            }
            speak(shown)
        }
    }

    /** Модель не должна повторять то, что Rose говорила в прошлых действиях. */
    private fun actionRepeatNote(recent: List<String>): String =
        if (recent.isEmpty()) {
            ""
        } else {
            "\nНе повторяй эти фразы и не начинай так же: " +
                recent.take(6).joinToString(" | ") + "."
        }

    /**
     * Команды глаз и рук. Все идут через службу доступности: сначала проверяем,
     * что доступ выдан, потом действие, потом ответ в ленту и голосом.
     */
    private fun eyesAction(
        raw: String,
        requireEyes: Boolean = true,
        block: suspend () -> String,
    ) {
        eyesJob?.cancel()
        eyesJob = viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = raw) }
            appendMessage(userRow)
            status = RoseStatus.THINKING
            val problem = if (requireEyes) RoseEyes.problemText(getApplication()) else null
            val text = if (problem != null) {
                problem
            } else {
                runCatching { block() }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    CrashLog.write("eyes", "команда не вышла: $error")
                    "Не получилось: ${error.message ?: error.javaClass.simpleName}."
                }
            }
            val shown = stripMarkdown(text)
            val roseRow = withContext(Dispatchers.IO) {
                chat.insert(fromUser = false, text = shown)
            }
            appendMessage(roseRow)
            speak(shown)
        }
    }

    /** Локальный ответ без службы доступности: список приложений, синонимы. */
    private fun replyAction(raw: String, block: suspend () -> String) {
        eyesJob?.cancel()
        eyesJob = viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) { chat.insert(fromUser = true, text = raw) }
            appendMessage(userRow)
            status = RoseStatus.THINKING
            val text = runCatching { block() }.getOrElse { error ->
                if (error is CancellationException) throw error
                CrashLog.write("reply", "команда не вышла: $error")
                "Не получилось: ${error.message ?: error.javaClass.simpleName}."
            }
            val roseRow = withContext(Dispatchers.IO) {
                chat.insert(fromUser = false, text = text)
            }
            appendMessage(roseRow)
            speak(text)
        }
    }

    /** Снимок экрана и вопрос модели со зрением: что открыто и что видно. */
    private suspend fun describeScreenshot(): String {
        if (!settings.isConfigured) return "Сначала заполни настройки API."
        val file = RoseEyes.screenshot(getApplication())
            ?: return "Не смогла снять экран: система не дала. Может, окно защищено."
        val bytes = withContext(Dispatchers.IO) { file.readBytes() }
        if (bytes.isEmpty()) return "Снимок пустой, экран не отдался."
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val prompt = "Это снимок моего экрана. Коротко по-русски, двумя-тремя фразами: " +
            "что открыто и что важного видно. Только по картинке, ничего не выдумывай."
        // Отдельная «модель для зрения» важнее основной: раньше снимок уходил
        // основной модели, даже если для картинок выбрана другая.
        val visionSettings = settings.copy(
            model = settings.visionModel.ifBlank { settings.model },
        )
        return runCatching {
            client.complete(
                settings = visionSettings,
                history = listOf(
                    ChatMessage(
                        role = "user",
                        content = prompt,
                        images = listOf(base64),
                    ),
                ),
                sessionId = goSessionId,
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            // Модель не видит картинки: текст экрана всё равно прочитаем,
            // это честнее, чем «не получилось».
            val blind = error.message?.contains("не видит картинки") == true
            val text = if (blind) runCatching { readScreenAnswer() }.getOrNull() else null
            if (blind && text != null && text.startsWith("Вижу на экране:")) {
                "Картинки эта модель не видит, смотрю по тексту экрана:\n" +
                    text.removePrefix("Вижу на экране:\n")
            } else {
                "Снимок сделала, но модель не ответила: ${error.message ?: "ошибка"}."
            }
        }
    }

    /** Открывает что угодно: известный мессенджер, своё прозвище или приложение. */
    private suspend fun openAndMaybeRead(query: String, read: Boolean): String {
        val context = getApplication<Application>()
        val resolved = store.aliasFor(query) ?: query
        val known = RoseApp.byAlias(resolved)
        val title: String
        val opened: Boolean
        if (known != null) {
            title = known.title
            opened = RoseEyes.open(context, known)
        } else {
            val found = InstalledApps.find(context, resolved)
                ?: return notFound(query, resolved)
            title = found.label
            opened = RoseEyes.openPackage(context, found.packageName)
        }
        if (!opened) return "Не смогла открыть «$title»."
        if (!read) return "Открываю $title."
        delay(1600)
        return readCurrent(title)
    }

    private fun notFound(query: String, resolved: String): String {
        val similar = InstalledApps.suggest(getApplication(), resolved, 3)
        return if (similar.isEmpty()) {
            "Такого приложения на телефоне нет. Если хочешь, перечислю, что стоит."
        } else {
            "Не нашла «$query». Похожие: " +
                similar.joinToString(", ") { it.label } + ". Какое из них открыть?"
        }
    }

    /** Что Rose реально видит на телефоне: ярлыки установленных приложений. */
    private suspend fun listApps(): String = withContext(Dispatchers.IO) {
        val labels = InstalledApps.all(getApplication())
            .map { it.label }
            .distinct()
            .sortedBy { it.lowercase(Locale.ROOT) }
        if (labels.isEmpty()) {
            "Не вижу установленных приложений: Android не отдал список."
        } else {
            val head = labels.take(40).joinToString(", ")
            val tail = if (labels.size > 40) " И ещё ${labels.size - 40}." else ""
            "Вижу ${labels.size} приложений: $head.$tail"
        }
    }

    private suspend fun readScreenAnswer(): String {
        val screen = RoseEyes.read() ?: return RoseEyes.NO_SCREEN
        val lines = usefulLines(screen.lines)
        if (lines.isEmpty()) return "На экране только пустые надписи, ничего не разобрать."
        return "Вижу на экране:\n" + lines.take(40).joinToString("\n").take(1500)
    }

    /** Открывает мессенджер, ждёт отрисовки и пересказывает, что на экране. */
    private suspend fun checkMessenger(app: RoseApp): String {
        if (!RoseEyes.open(getApplication(), app)) {
            return "${app.title} на телефоне не установлен."
        }
        delay(1600)
        return readCurrent(app.title)
    }

    /** Читает экран после открытия: пересказ моделью, иначе сырые строки. */
    private suspend fun readCurrent(title: String): String {
        var screen = RoseEyes.read()
        if (screen == null || screen.lines.size < 3) {
            delay(1000)
            screen = RoseEyes.read()
        }
        val snapshot = screen ?: return "$title открыла, но ${RoseEyes.NO_SCREEN}"
        val lines = usefulLines(snapshot.lines)
        if (lines.isEmpty()) return "В $title на экране пока пусто."

        val digest = lines.take(60).joinToString("\n").take(2500)
        return summarizeScreen(title, digest)
            ?: ("Вот что вижу в $title:\n" + lines.take(12).joinToString("\n").take(900))
    }

    /** Активные уведомления мессенджеров: быстрее и точнее, чем лезть в экран. */
    private suspend fun notificationsAnswer(app: RoseApp?): String {
        val active = RoseNotificationListener.active()
        if (active.isEmpty()) {
            if (app != null) return checkMessenger(app)
            return "Активных уведомлений нет: их либо прочитали, либо они не приходили. " +
                "Скажи «проверь ватсап» или «проверь ВК», и я открою и посмотрю экран."
        }
        val relevant = if (app == null) active else active.filter { it.packageName in app.packages }
        if (relevant.isEmpty() && app != null) return checkMessenger(app)
        val lines = relevant.take(12).map { item ->
            val name = when (item.packageName) {
                "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
                "com.vkontakte.android", "com.vk.im", "com.vk.android.messages" -> "ВК"
                else -> "Telegram"
            }
            val who = item.title.ifBlank { "без имени" }
            "$name, $who: ${item.text}"
        }
        return "Активные уведомления:\n" + lines.joinToString("\n").take(1200)
    }

    /** Убираем пустышки и служебные надписи, чтобы модель не тонула в мусоре. */
    private fun usefulLines(lines: List<String>): List<String> =
        lines.map { it.trim() }
            .filter { it.length >= 2 }
            .filterNot { it.equals("назад", true) || it.equals("поиск", true) }
            .distinct()

    private suspend fun summarizeScreen(title: String, screen: String): String? {
        if (!settings.isConfigured) return null
        val prompt = "Это текст с экрана «$title» на моём телефоне. " +
            "Коротко по-русски, двумя-тремя фразами: кто написал и о чём. " +
            "Только по этому тексту, ничего не выдумывай. " +
            "Если это не переписка, скажи, что видно.\n\n" + screen
        return runCatching {
            client.complete(
                settings = settings,
                history = listOf(ChatMessage(role = "user", content = prompt)),
                sessionId = goSessionId,
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
    }

    private fun sendToRose(
        text: String,
        pending: List<PendingAttachment> = emptyList(),
        unclear: Boolean = false,
    ) {
        if (!settings.isConfigured) {
            banner = "Сначала заполни настройки: адрес API, ключ и модель."
            showSettings = true
            status = RoseStatus.IDLE
            return
        }
        pendingAttachments = emptyList()
        clearNotice()
        status = RoseStatus.THINKING
        val stored = pending.map {
            ChatAttachment(it.kind, it.name, File(it.path).name)
        }
        val imageFile = pending.firstOrNull { it.kind == AttachmentKind.IMAGE }
            ?.let { File(it.path).name }
        replyJob = viewModelScope.launch {
            val userRow = withContext(Dispatchers.IO) {
                chat.insert(
                    fromUser = true,
                    text = text,
                    image = imageFile,
                    attachments = stored,
                )
            }
            appendMessage(userRow)
            speakGesture()
            val runMemory = bumpMemoryCounter()
            // Если фото смотрела запасная модель, честно помечаем это в ленте.
            var visionBy: String? = null
            try {
                val block = if (unclear) "" else contextBlock()
                val canon = runCatching { SelfStore(getApplication()).canon() }.getOrDefault("")
                val promptSettings = if (block.isBlank() && !unclear && canon.isBlank()) {
                    settings
                } else {
                    val extra = listOf(canon, if (unclear) UNCLEAR_LISTEN else block)
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                    settings.copy(personality = settings.personality + "\n\n" + extra)
                }
                val reply = withContext(Dispatchers.IO) {
                    client.complete(
                        settings = promptSettings,
                        history = conversation(),
                        sessionId = goSessionId,
                        onModelSwitched = { visionBy = it },
                    )
                }
                var clean = cleanReply(reply)
                // Модель иногда забывает, что у неё есть руки. Вместо шаблонной
                // шпаргалки даём ей один шанс ответить заново с напоминанием.
                if (looksLikeDenial(clean)) {
                    val retry = runCatching {
                        withContext(Dispatchers.IO) {
                            client.complete(
                                settings = promptSettings.copy(
                                    personality = promptSettings.personality + "\n\n" +
                                        ABILITY_NUDGE,
                                ),
                                history = conversation(),
                                sessionId = goSessionId,
                                onModelSwitched = { visionBy = it },
                            )
                        }
                    }.getOrNull()
                    val second = retry?.let { cleanReply(it) }
                    clean = if (second != null && !looksLikeDenial(second)) {
                        second
                    } else {
                        "Приложения на телефоне я открываю, экран вижу. Скажи, что открыть."
                    }
                }
                visionBy?.let { model ->
                    val noteRow = withContext(Dispatchers.IO) {
                        chat.insert(fromUser = false, text = "фото смотрела $model", kind = "note")
                    }
                    appendMessage(noteRow)
                }
                val roseRow = withContext(Dispatchers.IO) {
                    chat.insert(fromUser = false, text = clean)
                }
                appendMessage(roseRow)
                speak(clean)
                learnTastes(clean)
                if (runMemory) extractMemory()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                banner = e.message ?: "Не получилось получить ответ."
                status = RoseStatus.IDLE
            }
        }
    }

    /**
     * Считает сообщения человека и решает, пора ли тихо обновить память.
     * Считаем только живую переписку, а не команды: они не про человека.
     */
    private fun bumpMemoryCounter(): Boolean {
        if (!settings.autoMemory || !settings.isConfigured) return false
        val prefs = getApplication<Application>()
            .getSharedPreferences(MEMORY_PREFS, Application.MODE_PRIVATE)
        val next = prefs.getInt(KEY_MEMORY_COUNT, 0) + 1
        if (next < MEMORY_EVERY) {
            prefs.edit().putInt(KEY_MEMORY_COUNT, next).apply()
            return false
        }
        prefs.edit().putInt(KEY_MEMORY_COUNT, 0).apply()
        return true
    }

    /** Тихая добыча фактов и сюжетов: не тормозит ответ и не мешает озвучке. */
    private fun extractMemory() {
        viewModelScope.launch {
            try {
                val known = memory.facts()
                val dialogue = conversation(includeAttachments = false)
                // Памяти хватает текста: десять фото в фоновом разборе не нужны.
                val facts = MemoryAgent(client).extract(
                    settings = settings,
                    conversation = dialogue,
                    known = known,
                    sessionId = MEMORY_SESSION,
                )
                if (facts.isNotEmpty()) {
                    facts.forEach { memory.addFact(it) }
                    touchMemory()
                }
                // Незакрытые сюжеты: тихо, без отдельного запроса к человеку.
                val agent = ThreadAgent(client)
                val threads = agent.update(
                    settings = settings,
                    conversation = dialogue,
                    known = threadStore.all(),
                    sessionId = THREAD_SESSION,
                )
                if (threads.isNotEmpty()) {
                    agent.apply(threadStore, threads)
                    scheduleMemoryPush()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CrashLog.write("memory", "auto failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Короткий живой отклик, пока модель думает. */
    private fun speakGesture() {
        if (!settings.voiceGestures) return
        val phrase = GESTURES[kotlin.random.Random.nextInt(GESTURES.size)]
        Voice.speak(getApplication(), settings, phrase)
    }

    private fun speak(text: String) {
        narration = ""
        status = RoseStatus.SPEAKING
        Voice.speak(
            getApplication(),
            settings,
            text,
            done = {
                partial = ""
                status = RoseStatus.IDLE
            },
            onPiperError = { error ->
                banner = "Живой голос не завёлся: $error."
                if (!piperFailureLogged) {
                    piperFailureLogged = true
                    viewModelScope.launch {
                        val row = withContext(Dispatchers.IO) {
                            chat.insert(
                                false,
                                "Живой голос не завёлся ($error), говорю системным. " +
                                    "Подробности в настройках, кнопка «Отправить лог».",
                            )
                        }
                        appendMessage(row)
                    }
                }
            },
        )
    }

    /** Добавляет сообщение в ленту без дублей, если его уже подтянул reloadChat. */
    private fun appendMessage(row: ChatRow) {
        // Пустой пузырь не рисуем: ни текста, ни вложений, ни служебного типа.
        val hasContent = row.text.isNotBlank() ||
            row.image != null ||
            row.kind != null ||
            row.attachments.isNotEmpty()
        if (!hasContent) return
        messages = messages.filterNot { it.id == row.id } +
            UiMessage(
                row.id,
                row.fromUser,
                row.text,
                imagePath(row.image),
                row.kind,
                row.payload,
                row.createdAt,
                row.reaction,
                row.attachments,
            )
        runCatching { RoseWidget.refresh(getApplication()) }
    }

    private fun conversation(includeAttachments: Boolean = true): List<ChatMessage> {
        val recent = messages.takeLast(24)
        val lastAttachedId = recent
            .lastOrNull { it.fromUser && it.attachments.isNotEmpty() }
            ?.id
        val app = getApplication<Application>()
        val todayStart = LocalDate.now()
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val yesterdayStart = todayStart - 86_400_000L
        return recent.map { message ->
            val text = when {
                message.createdAt <= 0L || message.createdAt >= todayStart -> message.text
                message.createdAt >= yesterdayStart -> "Вчера: ${message.text}"
                else -> "${MemoryContext.shortDate(message.createdAt)}: ${message.text}"
            }
            val withAttachments = includeAttachments && message.id == lastAttachedId
            val images = if (withAttachments) {
                AttachmentStore.imagePayloads(
                    message.attachments
                        .filter { it.kind == AttachmentKind.IMAGE }
                        .map { AttachmentStore.absolutePath(app, it) },
                )
            } else {
                emptyList()
            }
            val files = if (withAttachments) textFilesBlock(message.attachments) else ""
            ChatMessage(
                role = if (message.fromUser) "user" else "assistant",
                content = listOf(text, files)
                    .filter { it.isNotBlank() }
                    .joinToString("\n\n"),
                images = images,
            )
        }
    }

    /** Текстовые вложения последнего сообщения: в промпт, с общим лимитом. */
    private fun textFilesBlock(attachments: List<ChatAttachment>): String {
        if (attachments.isEmpty()) return ""
        val app = getApplication<Application>()
        val parts = ArrayList<String>()
        var budget = TEXT_TOTAL_LIMIT
        for (item in attachments) {
            if (item.kind != AttachmentKind.TEXT || budget <= 0) continue
            val text = AttachmentStore
                .readText(AttachmentStore.absolutePath(app, item))
                ?.trim()
                .orEmpty()
            if (text.isEmpty()) continue
            val piece = "Файл «${item.name}»:\n" + text.take(budget)
            parts += piece
            budget -= piece.length
        }
        return parts.joinToString("\n\n")
    }

    private fun imagePath(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val dir = File(getApplication<Application>().filesDir, AttachmentStore.IMAGE_DIR)
        return File(dir, name).absolutePath
    }

    override fun onCleared() {
        speech.destroy()
        offlineEngine?.destroy()
        Voice.stop()
    }

    private companion object {
        /** Короткие ответы, которые можно отправлять голосом. */
        val SHORT_VOICE_OK = setOf("да", "нет", "ок", "угу", "неа")
        const val MEMORY_PREFS = "rose_memory_auto"
        const val KEY_MEMORY_COUNT = "user_count"
        const val MEMORY_EVERY = 8
        const val MEMORY_SESSION = "ses_rose_memory"
        const val THREAD_SESSION = "ses_rose_threads"
        const val EPISODE_SESSION = "ses_rose_episode"
        val GESTURES = listOf("Слушаю.", "Секунду.", "Сейчас.", "Угу.")
        const val LEGACY_MMS_DIR = "voice-mms"

        /** Общий бюджет символов на все текстовые файлы одного сообщения. */
        const val TEXT_TOTAL_LIMIT = 96_000

        /** «Запомни: тикток это MargyT» / «запомни тикток = MargyT». */
        val ALIAS_ADD = Regex(
            "^\\s*(?:роуз[,\\s!.]*)?запомни[,:]?\\s+(?:что\\s+)?(.+?)\\s+" +
                "(?:это|—|-|=)\\s+(.+?)\\s*$",
            RegexOption.IGNORE_CASE,
        )

        /** «Забудь тикток». */
        val ALIAS_FORGET = Regex(
            "^\\s*(?:роуз[,\\s!.]*)?забудь\\s+(.+?)\\s*$",
            RegexOption.IGNORE_CASE,
        )

        /** Фразы, которыми модель отказывается от собственных рук. */
        val DENIALS = listOf(
            "не умею лазить", "не умею открывать", "не залезаю",
            "не имею доступа к приложениям", "не могу открывать прилож",
            "не могу лазить по прилож",
        )

        /** Напоминание модели, если она забыла про службу доступности. */
        const val ABILITY_NUDGE: String =
            "Ты только что сказала, что не умеешь открывать приложения или читать экран. " +
                "Это неправда: у тебя есть глаза и руки на этом телефоне, служба " +
                "доступности открывает приложения, читает экран, нажимает и печатает. " +
                "Ответь заново, коротко и по делу, в своём характере."

        /**
         * Помечаем плохую слышимость. Личный контекст в такой реплике не
         * подкладываем: лишнего Rose не должна выдать, а ответ держим коротким.
         */
        const val UNCLEAR_LISTEN: String =
            "Тебя сейчас слышно плохо: тихий голос или шум, слова могли исказиться. " +
                "Ответь коротко по смыслу, не переспрашивай всё подряд. Если просят " +
                "действие, не выдумывай, что уже сделала: действия на паузе до " +
                "чёткой просьбы. Личное (память, дневник, факты, напоминания) сама " +
                "не поднимай."

        /** Действие уже выполнено приложением: Rose говорит о нём своими словами. */
        const val ACTION_NOTE: String =
            "Человек только что попросил действие, и приложение его уже выполнило " +
                "(или честно не смогло). Ниже факт. Скажи об этом одной короткой живой " +
                "фразой, до 12 слов, от себя, в женском роде. Не начинай с «Запомнила», " +
                "«Записала», «Готово» и не повторяй мою фразу целиком. Выбери свой угол: " +
                "сухой факт, лёгкая эмоция или короткий подкол, каждый раз по-новому. " +
                "Не выдумывай подробностей и не превращай это в отчёт."

        /** Английский отказ читать картинку: последний фильтр перед показом и речью. */
        val IMAGE_JUNK = listOf(
            "cannot read image", "can not read image", "can't read image",
            "unable to read image", "does not support image",
            "doesn't support image", "image input is not supported",
            "unsupported image", "not support vision",
        )

        /** Явные просьбы листать: чтобы «листья» в разговоре не крутили экран. */
        val SCROLL_WORDS = listOf(
            "пролист", "полист", "листни", "листай", "листать",
            "прокрут", "скролл", "свайп", "скип",
        )

        val AUTOPILOT_EMPTY = setOf("", "включись", "включи", "старт", "поехали", "давай")
    }
}
