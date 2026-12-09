package com.rose.assistant.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Десктопная JVM принимает флаг (?U), а Android компилирует регекспы через ICU
 * и падает с PatternSyntaxException. Именно так 0.15.1 вылетала на любой
 * команде про время: TimeParser не инициализировался. Юнит-тесты этого не
 * видели, потому что гоняются на JVM. Поэтому проверяем исходники глазами.
 */
class AndroidRegexSafetyTest {

    @Test
    fun `в исходниках нет регекспов с флагом U`() {
        val root = File("src/main/java")
        assertTrue("не нашла папку ${root.absolutePath}", root.isDirectory)

        val bad = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> line.contains("(?U)") }
                    .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
                    .asSequence()
            }
            .toList()

        assertTrue(
            "Android не умеет (?U) и падает с PatternSyntaxException:\n" +
                bad.joinToString("\n"),
            bad.isEmpty(),
        )
    }
}
