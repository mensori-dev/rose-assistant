package com.rose.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentCodecTest {

    @Test
    fun `кодек переживает разделители в именах`() {
        val items = listOf(
            ChatAttachment(AttachmentKind.IMAGE, "фото\n1.jpg", "img_1.jpg"),
            ChatAttachment(AttachmentKind.TEXT, "конспект\u0001дня.md", "file_2.txt"),
        )
        val decoded = AttachmentCodec.decode(AttachmentCodec.encode(items))
        assertEquals(2, decoded.size)
        assertEquals("img_1.jpg", decoded[0].file)
        assertEquals(AttachmentKind.TEXT, decoded[1].kind)
        assertFalse(decoded[1].name.contains('\n'))
        assertFalse(decoded[1].name.contains('\u0001'))
    }

    @Test
    fun `пустое и битое читается как пусто`() {
        assertTrue(AttachmentCodec.decode(null).isEmpty())
        assertTrue(AttachmentCodec.decode("").isEmpty())
        assertTrue(AttachmentCodec.decode("мусор").isEmpty())
        assertEquals(1, AttachmentCodec.decode("img\u0001a.jpg\u0001a.jpg").size)
    }

    @Test
    fun `лимит держит десять`() {
        val twelve = (1..12).map {
            ChatAttachment(AttachmentKind.IMAGE, "p$it.jpg", "img_$it.jpg")
        }
        assertEquals(MAX_ATTACHMENTS, AttachmentCodec.decode(AttachmentCodec.encode(twelve)).size)
    }

    @Test
    fun `остаток лимита считается честно`() {
        assertEquals(2, fitToLimit(8, 5))
        assertEquals(0, fitToLimit(10, 5))
        assertEquals(0, fitToLimit(12, 5))
        assertEquals(10, fitToLimit(0, 12))
        assertEquals(0, fitToLimit(0, 0))
    }

    @Test
    fun `текстовые расширения узнаются`() {
        assertTrue(isTextFileName("notes.md"))
        assertTrue(isTextFileName("Main.KT"))
        assertTrue(isTextFileName("data.json"))
        assertTrue(isTextFileName("README"))
        assertTrue(isTextFileName("Dockerfile"))
        assertFalse(isTextFileName("скан.pdf"))
        assertFalse(isTextFileName("фото.jpg"))
    }
}
