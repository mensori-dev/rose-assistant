package com.rose.assistant.data

import java.util.Locale

/**
 * Приведение живой речи к команде. Распознавание слышит «Роуз», «Роза», «эй»
 * и «пожалуйста» по-разному, а команды сравниваются с началом строки. Без
 * нормализации «Роза, напомни…» и «пожалуйста, поставь будильник» проходили
 * мимо и уходили в модель как болтовня.
 */
object CommandText {

    private val WAKE = Regex(
        "^(?:(?:эй|слушай|окей|ок|ну)[,\\s]+)*(?:роуз|роза|роз|роуза)" +
            "(?=$|[,\\s!.])(?:[,\\s!.]*)",
    )

    private val FILLERS = listOf(
        "пожалуйста", "будь добра", "будь добр", "можешь пожалуйста",
        "можешь", "слушай", "эй", "окей", "ок", "ну",
    )

    fun normalize(raw: String): String {
        var text = raw.lowercase(Locale.ROOT).replace('ё', 'е').trim()
        var changed = true
        while (changed) {
            changed = false
            val withoutWake = text.replaceFirst(WAKE, "").trimStart(',', '!', '.', ' ')
            if (withoutWake != text) {
                text = withoutWake
                changed = true
            }
            FILLERS.forEach { filler ->
                val next = text.replaceFirst(
                    Regex(
                        "^" + Regex.escape(filler) + "(?=$|[,\\s!.])" + "(?:[,\\s!.]*)",
                    ),
                    "",
                )
                if (next != text) {
                    text = next
                    changed = true
                }
            }
        }
        return text.trim()
    }
}
