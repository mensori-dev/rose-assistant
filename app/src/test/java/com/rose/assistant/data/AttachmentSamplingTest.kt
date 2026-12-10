package com.rose.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentSamplingTest {

    @Test
    fun `маленькая картинка не режется`() {
        assertEquals(1, AttachmentStore.sampleSize(800, 600, 1024))
    }

    @Test
    fun `двенадцать мегапикселей режутся при декодировании`() {
        assertEquals(2, AttachmentStore.sampleSize(4000, 3000, 1024))
    }

    @Test
    fun `огромный снимок режется сильнее`() {
        assertEquals(8, AttachmentStore.sampleSize(12000, 9000, 1024))
    }

    @Test
    fun `нулевые размеры не роняют`() {
        assertEquals(1, AttachmentStore.sampleSize(0, 0, 1024))
        assertEquals(1, AttachmentStore.sampleSize(4000, 3000, 0))
    }
}
