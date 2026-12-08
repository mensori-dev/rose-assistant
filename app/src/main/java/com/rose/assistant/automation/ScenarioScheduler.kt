package com.rose.assistant.automation

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Будильники сценариев. Один pending intent на сценарий: будильник ставится
 * на nextRunAt, после прогона пересчитывается. Окно и шаг хранятся в базе,
 * поэтому перезагрузка ничего не теряет.
 */
object ScenarioScheduler {

    const val EXTRA_ID = "scenario_id"

    fun ensureScheduled(context: Context) {
        val store = ScenarioStore(context)
        runCatching { store.ensureSeeded() }
        store.all().forEach { schedule(context, it, store) }
    }

    fun schedule(
        context: Context,
        scenario: Scenario,
        store: ScenarioStore = ScenarioStore(context),
    ) {
        if (scenario.id <= 0) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context, scenario.id)
        manager.cancel(pending)

        if (!scenario.enabled || scenario.intervalMinutes <= 0) {
            store.setNextRun(scenario.id, null)
            return
        }
        val next = ScenarioSchedule.nextRun(
            from = System.currentTimeMillis(),
            intervalMinutes = scenario.intervalMinutes,
            windowStart = scenario.windowStart,
            windowEnd = scenario.windowEnd,
        ) ?: run {
            store.setNextRun(scenario.id, null)
            return
        }
        store.setNextRun(scenario.id, next)
        try {
            val exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
            if (exact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
            }
        } catch (e: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
        }
    }

    fun cancel(context: Context, scenarioId: Long) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        manager.cancel(pendingIntent(context, scenarioId))
        ScenarioStore(context).setNextRun(scenarioId, null)
    }

    fun requestCode(scenarioId: Long): Int = (8000 + scenarioId).toInt()

    private fun pendingIntent(context: Context, scenarioId: Long): PendingIntent {
        val intent = Intent(context, ScenarioAlarmReceiver::class.java)
            .putExtra(EXTRA_ID, scenarioId)
        return PendingIntent.getBroadcast(
            context,
            requestCode(scenarioId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class ScenarioAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ScenarioScheduler.EXTRA_ID, -1)
        if (id <= 0) return
        // Сразу переставляем следующий будильник: даже если служба не поднимется,
        // серия не оборвётся.
        runCatching {
            ScenarioStore(context).byId(id)?.let { ScenarioScheduler.schedule(context, it) }
        }
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ScenarioService::class.java)
                    .putExtra(ScenarioScheduler.EXTRA_ID, id),
            )
        } catch (_: Exception) {
            // Следующий будильник уже стоит, служба поднимется по нему.
        }
    }
}
