package com.rose.assistant.data.notes

/**
 * Дело из копилки. Это не факт памяти: заметки не подмешиваются в ответы
 * и живут отдельно, пока человек сам не скажет «что в заметках».
 */
data class Note(
    val id: Long = 0,
    val text: String,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val doneAt: Long? = null,
)
