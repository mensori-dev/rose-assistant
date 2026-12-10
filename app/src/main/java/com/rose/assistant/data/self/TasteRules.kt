package com.rose.assistant.data.self

/**
 * Как рождается вкус.
 *
 * Не по команде «с этого дня тебе нравится X», а как у людей: она несколько
 * раз выбирает одно и то же, говорит об этом с эмоцией или спорит, когда ей
 * возражают. Одно равнодушное «неплохо» вкусом не становится.
 *
 * Здесь только чистая логика, без Android: её удобно проверять тестами.
 */
object TasteRules {

    data class Candidate(
        /** Что именно нравится: «дождь», «утренняя суета». */
        val theme: String,
        /** like или dislike. */
        val kind: String,
        /** Была эмоция: «обожаю», «ненавижу», восклицание. */
        val emotional: Boolean,
    )

    private val LIKE = listOf(
        "люблю", "обожаю", "мне нравится", "мне нравятся", "по душе",
        "мое любимое", "моё любимое",
    )
    private val DISLIKE = listOf(
        "не люблю", "ненавижу", "терпеть не могу", "не переношу",
        "меня бесит", "раздражает",
    )
    private val EMOTION = listOf("очень", "безумно", "жутко", "обожаю", "ненавижу", "просто")

    /** Слишком общие темы: это не вкус, а вода. */
    private val EMPTY_THEMES = setOf(
        "это", "всё", "все", "такое", "такой", "так", "тебя", "тебе", "себя",
    )

    /** Вкус не должен превращаться в хранение паролей и карт. */
    private val SECRETS = listOf(
        "пароль", "код из смс", "код из sms", "токен", "номер карты", "cvv",
    )

    fun candidates(reply: String): List<Candidate> {
        val text = reply.lowercase().replace('ё', 'е')
        if (text.length < 6) return emptyList()
        if (SECRETS.any { text.contains(it) }) return emptyList()
        val out = ArrayList<Candidate>()
        for (marker in LIKE) {
            var from = 0
            while (true) {
                val index = text.indexOf(marker, from)
                if (index < 0) break
                val theme = themeAfter(text, index + marker.length)
                if (theme != null) {
                    out += Candidate(theme, "like", hasEmotion(text, index))
                }
                from = index + marker.length
            }
        }
        for (marker in DISLIKE) {
            var from = 0
            while (true) {
                val index = text.indexOf(marker, from)
                if (index < 0) break
                val theme = themeAfter(text, index + marker.length)
                if (theme != null) {
                    out += Candidate(theme, "dislike", hasEmotion(text, index))
                }
                from = index + marker.length
            }
        }
        return out.distinctBy { it.kind to it.theme }
    }

    /**
     * Пора ли записывать вкус. Считаем подтверждения: два раза с эмоцией или
     * три раза без неё. Возвращает true, когда тема созрела.
     */
    fun ready(count: Int, emotional: Boolean): Boolean =
        (count >= 2 && emotional) || count >= 3

    /** Похожесть тем: «дождь» и «дождь» — одно, «дождь» и «дожди» тоже. */
    fun sameTheme(a: String, b: String): Boolean {
        val left = normalize(a)
        val right = normalize(b)
        if (left == right) return true
        if (left.length < 4 || right.length < 4) return false
        return left.startsWith(right.take(4)) && right.startsWith(left.take(4))
    }

    /** Старые вкусы тускнеют: через два месяца без упоминаний это уже прошлое. */
    fun faded(lastMentionedAt: Long, now: Long): Boolean =
        now - lastMentionedAt > 60L * 24 * 60 * 60_000L

    private fun themeAfter(text: String, start: Int): String? {
        val tail = text.substring(start).trimStart(' ', ':', ',', '-', '—')
        if (tail.isEmpty()) return null
        val theme = tail
            .takeWhile { it != '.' && it != '!' && it != '?' && it != ',' && it != ';' && it != '\n' }
            .trim()
            .removePrefix("когда ")
            .removePrefix("что ")
            .trim()
        if (theme.length !in 3..60) return null
        if (theme in EMPTY_THEMES) return null
        // Целое предложение это не тема, а рассуждение.
        if (theme.split(' ').size > 6) return null
        return theme
    }

    private fun hasEmotion(text: String, at: Int): Boolean {
        val window = text.substring(maxOf(0, at - 20), minOf(text.length, at + 80))
        return window.contains('!') || EMOTION.any { window.contains(it) }
    }

    private fun normalize(text: String): String =
        text.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^а-яa-z0-9 ]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
