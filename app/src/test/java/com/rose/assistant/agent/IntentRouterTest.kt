package com.rose.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRouterTest {

    @Test
    fun requestsLookLikeActions() {
        assertTrue(IntentRouter.looksLikeAction("напиши маме в ватсапе что опаздываю"))
        assertTrue(IntentRouter.looksLikeAction("открой тикток и пролистай 5"))
        assertTrue(IntentRouter.looksLikeAction("Роуз, нажми лайк"))
        assertTrue(IntentRouter.looksLikeAction("пожалуйста, проверь телеграм"))
        assertTrue(IntentRouter.looksLikeAction("что мне написали в телеге"))
    }

    @Test
    fun questionsAndChatStayChat() {
        assertFalse(IntentRouter.looksLikeAction("как дела"))
        assertFalse(IntentRouter.looksLikeAction("привет"))
        assertFalse(IntentRouter.looksLikeAction("сколько лидов"))
        assertFalse(IntentRouter.looksLikeAction("как открыть тикток"))
        assertFalse(IntentRouter.looksLikeAction("почему небо синее"))
    }

    /**
     * Живые фразы с запятыми и «и» раньше улетали телефонному агенту.
     * Теперь это разговор, а не приказ.
     */
    @Test
    fun emotionalChatIsNotACommand() {
        assertFalse(
            IntentRouter.looksLikeAction(
                "да не, в плане то что меня это заебало, мне до общаги 2 минуты " +
                    "дойти и пары закончились и тут ебаная опасность",
            ),
        )
        assertFalse(
            IntentRouter.looksLikeAction(
                "а ты с характером девочка оказывается хаха и с юмором, сучка ты моя",
            ),
        )
        assertFalse(
            IntentRouter.looksLikeAction(
                "это было любя ну ты чего, можно я тебя буду называть сучкой моей",
            ),
        )
        // А настоящая цепочка команд остаётся приказом.
        assertTrue(IntentRouter.looksLikeAction("открой тикток и пролистай 10"))
        assertTrue(IntentRouter.looksLikeAction("открой телегу, проверь сообщения"))
    }

    @Test
    fun plainJsonIsParsed() {
        val intent = IntentRouter.parse(
            """{"action":"read","app":"телеграм","text":"","count":1}""",
        )
        assertNotNull(intent)
        assertEquals(IntentRouter.READ, intent!!.action)
        assertEquals("телеграм", intent.app)
        assertTrue(intent.isAction)
    }

    @Test
    fun markdownAndChatterAroundJsonSurvive() {
        val raw = "Конечно:\n```json\n{\"action\":\"open\",\"app\":\"ютуб\"}\n```"
        val intent = IntentRouter.parse(raw)
        assertNotNull(intent)
        assertEquals(IntentRouter.OPEN, intent!!.action)
        assertEquals("ютуб", intent.app)
    }

    @Test
    fun scrollKeepsCountAndDirection() {
        val intent = IntentRouter.parse("""{"action": "scroll", "count": "7", "up": true}""")
        assertNotNull(intent)
        assertEquals(IntentRouter.SCROLL, intent!!.action)
        assertEquals(7, intent.count)
        assertTrue(intent.up)
    }

    @Test
    fun garbageIsNotAnAction() {
        assertNull(IntentRouter.parse("не поняла вопрос"))
        assertNull(IntentRouter.parse(""))
        assertNull(IntentRouter.parse("""{"action":}"""))
    }

    @Test
    fun unknownActionFallsBackToChat() {
        val intent = IntentRouter.parse("""{"action":"fly","app":"ковёр"}""")
        assertNotNull(intent)
        assertEquals(IntentRouter.CHAT, intent!!.action)
        assertFalse(intent.isAction)
    }

    @Test
    fun chatActionIsNotAnAction() {
        val intent = IntentRouter.parse("""{"action":"chat"}""")
        assertNotNull(intent)
        assertFalse(intent!!.isAction)
    }
}
