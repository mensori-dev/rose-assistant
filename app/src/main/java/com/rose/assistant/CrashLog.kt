package com.rose.assistant

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Чёрный ящик: пишет события и падения в файл rose-log.txt на телефоне.
 * Лог можно отправить прямо из настроек, adb не нужен.
 */
object CrashLog {

    private const val FILE_NAME = "rose-log.txt"
    private const val OLD_FILE_NAME = "rose-log.old.txt"
    private const val MAX_BYTES = 256 * 1024L

    @Volatile private var app: Context? = null

    /** Вызывать один раз в Application.onCreate. */
    fun init(context: Context) {
        app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                write("CRASH", "${error.javaClass.name}: ${error.message}\n${error.stackTraceToString()}")
            } catch (_: Throwable) {
                // Даже запись лога не должна мешать штатному падению.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun write(tag: String, message: String) {
        // В юнит-тестах android.util.Log недоступен: журнал не должен из-за
        // этого ронять логику, которую проверяют тесты.
        try {
            Log.d("RoseLog", "$tag $message")
        } catch (_: Throwable) {
            // В юнит-тестах android.util.Log недоступен: журнал не должен
            // из-за этого ронять логику, которую проверяют тесты.
        }
        val context = app ?: return
        try {
            val file = file(context)
            if (file.length() > MAX_BYTES) {
                val old = File(context.filesDir, OLD_FILE_NAME)
                old.delete()
                file.renameTo(old)
            }
            val time = SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(Date())
            file.appendText("$time $tag $message\n", Charsets.UTF_8)
        } catch (_: Throwable) {
            // Лог не должен ронять приложение.
        }
    }

    /** Последние [max] символов лога, чтобы не гонять мегабайты в шаринг. */
    fun readTail(context: Context, max: Int = 60_000): String =
        try {
            file(context).readText(Charsets.UTF_8).takeLast(max)
        } catch (_: Throwable) {
            ""
        }

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)
}
