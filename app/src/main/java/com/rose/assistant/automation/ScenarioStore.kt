package com.rose.assistant.automation

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.rose.assistant.data.local.RoseDb
import org.json.JSONArray
import org.json.JSONObject

/** Хранилище сценариев в SQLite: список, правки, итоги прогонов. */
class ScenarioStore(context: Context) {

    private val db = RoseDb(context.applicationContext)

    fun all(): List<Scenario> {
        db.readableDatabase.rawQuery(
            "SELECT * FROM scenarios ORDER BY created_at ASC",
            null,
        ).use { cursor ->
            val result = ArrayList<Scenario>()
            while (cursor.moveToNext()) result += cursor.toScenario()
            return result
        }
    }

    fun byId(id: Long): Scenario? {
        db.readableDatabase.rawQuery(
            "SELECT * FROM scenarios WHERE id = ?",
            arrayOf(id.toString()),
        ).use { cursor ->
            return if (cursor.moveToNext()) cursor.toScenario() else null
        }
    }

    fun firstInbox(): Scenario? = all().firstOrNull { it.type == ScenarioType.INBOX }

    /**
     * Деловой обход заводится один раз при первом запуске. Если сценариев
     * вообще нет, создаём его включённым: в этом и был смысл обхода.
     */
    fun ensureSeeded(): Scenario {
        all().firstOrNull { it.type == ScenarioType.INBOX }?.let { return it }
        if (all().isEmpty()) {
            val id = insert(
                Scenario(
                    name = "Деловой обход",
                    type = ScenarioType.INBOX,
                    enabled = true,
                    intervalMinutes = Scenario.DEFAULT_INTERVAL,
                    windowStart = Scenario.DEFAULT_WINDOW_START,
                    windowEnd = Scenario.DEFAULT_WINDOW_END,
                    deepPass = false,
                ),
            )
            byId(id)?.let { return it }
        }
        // Есть другие сценарии, но делового нет: создаём выключенным.
        val id = insert(
            Scenario(
                name = "Деловой обход",
                type = ScenarioType.INBOX,
                enabled = false,
            ),
        )
        return byId(id) ?: Scenario(name = "Деловой обход")
    }

    fun insert(scenario: Scenario): Long {
        val values = ContentValues().apply {
            put("name", scenario.name)
            put("type", scenario.type)
            put("task", scenario.task)
            put("steps", stepsToJson(scenario.steps))
            put("enabled", if (scenario.enabled) 1 else 0)
            put("interval_minutes", scenario.intervalMinutes)
            put("window_start", scenario.windowStart)
            put("window_end", scenario.windowEnd)
            put("deep_pass", if (scenario.deepPass) 1 else 0)
            put("last_status", scenario.lastStatus)
            put("last_result", scenario.lastResult)
            put("created_at", scenario.createdAt)
        }
        return db.writableDatabase.insert("scenarios", null, values)
    }

    fun setEnabled(id: Long, enabled: Boolean) {
        update(id, ContentValues().apply { put("enabled", if (enabled) 1 else 0) })
    }

    fun setSchedule(id: Long, intervalMinutes: Int, windowStart: Int, windowEnd: Int) {
        update(
            id,
            ContentValues().apply {
                put("interval_minutes", intervalMinutes.coerceIn(5, 24 * 60))
                put("window_start", windowStart.coerceIn(0, 24 * 60))
                put("window_end", if (windowEnd <= windowStart) 24 * 60 else windowEnd.coerceIn(0, 24 * 60))
            },
        )
    }

    fun setDeepPass(id: Long, enabled: Boolean) {
        update(id, ContentValues().apply { put("deep_pass", if (enabled) 1 else 0) })
    }

    fun setNextRun(id: Long, nextRunAt: Long?) {
        update(
            id,
            ContentValues().apply {
                if (nextRunAt == null) putNull("next_run_at") else put("next_run_at", nextRunAt)
            },
        )
    }

    fun markRun(id: Long, at: Long, status: String, result: String) {
        update(
            id,
            ContentValues().apply {
                put("last_run_at", at)
                put("last_status", status)
                put("last_result", result.take(500))
            },
        )
    }

    private fun update(id: Long, values: ContentValues) {
        db.writableDatabase.update("scenarios", values, "id = ?", arrayOf(id.toString()))
    }

    private fun Cursor.toScenario(): Scenario = Scenario(
        id = getLong(getColumnIndexOrThrow("id")),
        name = getString(getColumnIndexOrThrow("name")),
        type = getString(getColumnIndexOrThrow("type")),
        task = getString(getColumnIndexOrThrow("task")),
        steps = stepsFromJson(getString(getColumnIndexOrThrow("steps"))),
        enabled = getInt(getColumnIndexOrThrow("enabled")) == 1,
        intervalMinutes = getInt(getColumnIndexOrThrow("interval_minutes")),
        windowStart = getInt(getColumnIndexOrThrow("window_start")),
        windowEnd = getInt(getColumnIndexOrThrow("window_end")),
        deepPass = getInt(getColumnIndexOrThrow("deep_pass")) == 1,
        lastRunAt = getLongOrNull("last_run_at"),
        nextRunAt = getLongOrNull("next_run_at"),
        lastStatus = getString(getColumnIndexOrThrow("last_status")),
        lastResult = getString(getColumnIndexOrThrow("last_result")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
    )

    private fun Cursor.getLongOrNull(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }

    companion object {

        fun stepsToJson(steps: List<ScenarioStep>): String = JSONArray().apply {
            steps.forEach { step ->
                put(
                    JSONObject()
                        .put("kind", step.kind)
                        .put("value", step.value)
                        .put("count", step.count)
                        .put("down", step.down),
                )
            }
        }.toString()

        fun stepsFromJson(raw: String?): List<ScenarioStep> {
            if (raw.isNullOrBlank()) return emptyList()
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            val steps = ArrayList<ScenarioStep>()
            for (i in 0 until array.length()) {
                val json = array.optJSONObject(i) ?: continue
                steps += ScenarioStep(
                    kind = json.optString("kind"),
                    value = json.optString("value"),
                    count = json.optInt("count", 1),
                    down = json.optBoolean("down", true),
                )
            }
            return steps
        }
    }
}
