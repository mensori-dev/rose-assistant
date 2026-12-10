package com.rose.assistant.data.notes

import android.content.Context
import android.content.Intent
import com.rose.assistant.CrashLog

/**
 * Черновик заметки в Google Keep.
 *
 * Публичного API записи у Keep нет, поэтому честный предел такой: открываем
 * готовый черновик с уже вписанным текстом, человеку остаётся нажать
 * «Сохранить». Если Keep не установлен, тихо остаёмся на своих заметках:
 * ничего не теряется и никто не пугается ошибкой.
 */
object KeepDraft {

    private const val KEEP_PACKAGE = "com.google.android.keep"

    fun open(context: Context, text: String): Boolean {
        if (text.isBlank()) return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage(KEEP_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CrashLog.write("notes", "черновик Keep открыт")
            true
        } catch (error: Throwable) {
            // Нет Keep или система не дала окно из фона: заметка уже своя.
            CrashLog.write("notes", "Keep недоступен: $error")
            false
        }
    }
}
