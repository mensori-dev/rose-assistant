package com.rose.assistant.automation

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.AlarmClock
import android.provider.Settings
import com.rose.assistant.CrashLog

/**
 * Будильники и таймеры отдаём системным часам, а не своим будильникам:
 * приложение может быть убито, телефон уйти в глубокий сон, а системный
 * будильник всё равно прозвонит и переживёт перезагрузку.
 *
 * Результат честный: вызывающий код не должен говорить «поставила», если
 * интент не ушёл. Раньше сбой запуска из фона выглядел как успех.
 */
object PhoneClock {

    /** Чем закончилась попытка открыть часы. */
    sealed interface Result {
        /** Интент ушёл в системные часы. */
        data object Ok : Result

        /** На телефоне нет приложения, которое умеет ставить часы. */
        data object NoClockApp : Result

        /** Android не разрешил запуск активности из фона (нет окна поверх). */
        data object Blocked : Result

        /** Система запретила само действие: часы требуют разрешения. */
        data object Denied : Result

        /** Приложение часов ответило ошибкой. */
        data class Failed(val reason: String) : Result
    }

    fun setAlarm(context: Context, hour: Int, minute: Int, label: String): Result {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return start(context, intent)
    }

    fun setTimer(context: Context, seconds: Int, label: String): Result {
        if (seconds <= 0) return Result.Failed("непонятное время")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return start(context, intent)
    }

    private fun start(context: Context, intent: Intent): Result {
        val overlays = Settings.canDrawOverlays(context)
        val foreground = isForeground(context)
        CrashLog.write(
            "clock",
            "launch ${intent.action}: overlays=$overlays foreground=$foreground " +
                "sdk=${Build.VERSION.SDK_INT}",
        )
        // С Android 10 запуск активности из фона молча режется, без исключения.
        // Окно поверх (островок) или свой экран на переднем плане снимают запрет.
        if (!overlays && !foreground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return Result.Blocked
        }
        return try {
            context.startActivity(intent)
            Result.Ok
        } catch (_: android.content.ActivityNotFoundException) {
            CrashLog.write("clock", "no clock app for ${intent.action}")
            Result.NoClockApp
        } catch (error: SecurityException) {
            CrashLog.write("clock", "security: ${error.message}")
            Result.Denied
        } catch (error: Exception) {
            CrashLog.write("clock", "fail: $error")
            Result.Failed(error.javaClass.simpleName)
        }
    }

    /** Свой экран на переднем плане тоже даёт право стартовать активность. */
    private fun isForeground(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        val self = manager.runningAppProcesses
            ?.firstOrNull { it.pid == Process.myPid() }
            ?: return false
        return self.importance ==
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
