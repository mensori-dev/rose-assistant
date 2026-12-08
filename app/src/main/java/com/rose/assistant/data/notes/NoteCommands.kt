package com.rose.assistant.data.notes

import java.util.Locale

/** Что человек попросил сделать с копилкой. Разбор чистый, без Android. */
sealed interface NoteCommand {
    data class Add(val text: String) : NoteCommand
    data object ListAll : NoteCommand
    data class Done(val query: String) : NoteCommand
    data class Delete(val query: String) : NoteCommand
    data object ClearDone : NoteCommand
    data object ClearAll : NoteCommand
}

/**
 * Голосовые команды копилки. «Запомни» остаётся памятью-фактом, а «запиши»
 * становится делом, поэтому разбор живёт отдельно от напоминаний.
 */
object NoteCommands {

    fun parse(raw: String): NoteCommand? {
        val text = raw.trim()
        if (text.isBlank()) return null
        val body = text.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replaceFirst(Regex("^роуз[,\\s!.]*"), "")
            .trim()
        val clean = body.trim('!', '.', ',', ' ', '?')

        if (clean in LIST_PHRASES) return NoteCommand.ListAll
        if (clean in CLEAR_DONE) return NoteCommand.ClearDone
        if (clean in CLEAR_ALL) return NoteCommand.ClearAll

        ADD.find(text)?.let { match ->
            val note = match.groupValues[1].trim().trim('"', '«', '»', '.', ' ')
            if (note.isNotBlank() && note.lowercase(Locale.ROOT) != "в заметки") {
                return NoteCommand.Add(note.take(200))
            }
        }

        DONE.find(body)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotBlank()) return NoteCommand.Done(query)
        }

        DELETE.find(body)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotBlank()) return NoteCommand.Delete(query)
        }

        return null
    }

    private val LIST_PHRASES = setOf(
        "заметки", "мои заметки", "покажи заметки", "что в заметках", "что у меня в заметках",
        "список заметок", "какие заметки", "что записано", "что я записала", "что я записал",
        "заметки на сегодня",
    )

    private val CLEAR_DONE = setOf(
        "очисти выполненные заметки", "убери выполненные заметки", "удали выполненные заметки",
        "вычеркни выполненные", "убери сделанные", "очисти сделанные",
    )

    private val CLEAR_ALL = setOf(
        "очисти заметки", "удали все заметки", "убери все заметки", "очисти все заметки",
        "вычеркни все заметки",
    )

    private val ADD = Regex(
        "^\\s*(?:роуз[,\\s!.]*)?(?:" +
            "запиши(?:\\s+в\\s+заметки)?|запишите(?:\\s+в\\s+заметки)?|" +
            "добавь(?:\\s+в\\s+заметки)?|создай\\s+заметку|новая\\s+заметка|заметка" +
            ")\\s*[:,\\-]?\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )

    private val DONE = Regex(
        "^(?:вычеркни|зачеркни|отметь|отметь\\s+выполненной|сделала|выполнила|готово)\\s+" +
            "(?:заметку\\s+)?(?:про|об|о)?\\s*(.+)$",
    )

    private val DELETE = Regex(
        "^(?:удали|убери|сотри)\\s+(?:заметку\\s+)?(?:про|об|о)?\\s*(.+)$",
    )
}
