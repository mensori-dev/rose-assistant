package com.rose.assistant.data.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteCommandsTest {

    @Test
    fun `запиши с двоеточием`() {
        val command = NoteCommands.parse("запиши: позвонить сантехнику")
        assertTrue(command is NoteCommand.Add)
        assertEquals("позвонить сантехнику", (command as NoteCommand.Add).text)
    }

    @Test
    fun `запиши в заметки`() {
        val command = NoteCommands.parse("Роуз, запиши в заметки купить хлеб")
        assertTrue(command is NoteCommand.Add)
        assertEquals("купить хлеб", (command as NoteCommand.Add).text)
    }

    @Test
    fun `что в заметках`() {
        assertEquals(NoteCommand.ListAll, NoteCommands.parse("что в заметках?"))
    }

    @Test
    fun `вычеркни заметку про`() {
        val command = NoteCommands.parse("вычеркни заметку про сантехника")
        assertTrue(command is NoteCommand.Done)
        assertEquals("сантехника", (command as NoteCommand.Done).query)
    }

    @Test
    fun `удали заметку про`() {
        val command = NoteCommands.parse("удали заметку про сантехника")
        assertTrue(command is NoteCommand.Delete)
        assertEquals("сантехника", (command as NoteCommand.Delete).query)
    }

    @Test
    fun `очисти заметки`() {
        assertEquals(NoteCommand.ClearAll, NoteCommands.parse("очисти заметки"))
        assertEquals(NoteCommand.ClearDone, NoteCommands.parse("убери выполненные заметки"))
    }

    @Test
    fun `напоминание не заметка`() {
        assertNull(NoteCommands.parse("напомни в 18:30 купить хлеб"))
    }

    @Test
    fun `память не заметка`() {
        assertNull(NoteCommands.parse("запомни: я люблю кофе без сахара"))
    }
}
