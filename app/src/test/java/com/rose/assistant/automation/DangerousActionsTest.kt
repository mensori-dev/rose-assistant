package com.rose.assistant.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DangerousActionsTest {

    @Test
    fun sendAndPayAreDangerous() {
        assertTrue(DangerousActions.isDangerous("Отправить"))
        assertTrue(DangerousActions.isDangerous("Оплатить"))
        assertTrue(DangerousActions.isDangerous("Delete"))
        assertTrue(DangerousActions.isDangerous("Подтвердить"))
    }

    @Test
    fun scrollAndBackAreSafe() {
        assertFalse(DangerousActions.isDangerous("Прокрутить вниз"))
        assertFalse(DangerousActions.isDangerous("Назад"))
        assertFalse(DangerousActions.isDangerous("Лайк"))
    }

    @Test
    fun bankPackagesAreBlockedForAgent() {
        assertTrue(DangerousActions.isDangerousPackage("ru.sberbankmobile"))
        assertTrue(DangerousActions.isDangerousPackage("com.idamob.tinkoff.android"))
        assertFalse(DangerousActions.isDangerousPackage("com.zhiliaoapp.musically"))
    }
}
