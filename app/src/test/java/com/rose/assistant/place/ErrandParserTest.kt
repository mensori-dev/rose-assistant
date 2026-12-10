package com.rose.assistant.place

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Поручение ловим только по будущему намерению. Рассказ о прошлом и
 * разговор про аптеку не должны превращаться в напоминание.
 */
class ErrandParserTest {

    @Test
    fun `будущие дела распознаются`() {
        assertEquals("pharmacy", ErrandParser.parse("собираюсь в аптеку после пары")?.category)
        assertEquals("bank", ErrandParser.parse("надо в банк")?.category)
        assertEquals("shop", ErrandParser.parse("куплю корм коту")?.category)
        assertEquals("post", ErrandParser.parse("зайду на почту за посылкой")?.category)
        assertEquals("cafe", ErrandParser.parse("по пути загляну в кафе")?.category)
    }

    @Test
    fun `прошлое и болтовня не становятся поручением`() {
        assertNull(ErrandParser.parse("я был в банке вчера"))
        assertNull(ErrandParser.parse("расскажи про аптеку"))
        assertNull(ErrandParser.parse("блин, опоздал"))
        assertNull(ErrandParser.parse(""))
    }

    @Test
    fun `человеческие названия мест`() {
        assertEquals("аптека", ErrandParser.placeName("pharmacy"))
        assertEquals("магазин", ErrandParser.placeName("shop"))
        assertEquals("место", ErrandParser.placeName("unknown"))
    }
}
