package com.rose.assistant.data.memory

/** Короткий итог дня: что обсуждали и что решили. Хранится локально. */
data class Episode(
    val day: String,
    val summary: String,
    val createdAt: Long,
)
