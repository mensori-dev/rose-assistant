package com.rose.assistant.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import com.rose.assistant.data.local.Approval
import com.rose.assistant.data.local.Batch
import com.rose.assistant.data.local.BatchItem
import com.rose.assistant.data.local.Channels
import com.rose.assistant.data.local.ChatMessageRow
import com.rose.assistant.data.local.FollowUp
import com.rose.assistant.data.local.ImportResult
import com.rose.assistant.data.local.JournalRow
import com.rose.assistant.data.local.Lead
import com.rose.assistant.data.local.LeadStatus
import com.rose.assistant.data.local.PlannedMessage
import com.rose.assistant.data.local.RoseDb
import com.rose.assistant.data.local.SalesCounts
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class SalesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = RoseDb(appContext)

    // ---------- Лиды ----------

    fun listLeads(status: String?, search: String): List<Lead> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        if (!status.isNullOrBlank()) {
            where += "status = ?"
            args += status
        }
        if (search.isNotBlank()) {
            where += "(name LIKE ? OR phone LIKE ? OR niche LIKE ? OR city LIKE ?)"
            val q = "%${search.trim()}%"
            repeat(4) { args += q }
        }
        val sql = buildString {
            append("SELECT * FROM leads")
            if (where.isNotEmpty()) append(" WHERE ").append(where.joinToString(" AND "))
            append(" ORDER BY created_at DESC LIMIT 500")
        }
        db.readableDatabase.rawQuery(sql, args.toTypedArray()).use { cursor ->
            val result = ArrayList<Lead>()
            while (cursor.moveToNext()) result += cursor.toLead()
            return result
        }
    }

    fun lead(id: Long): Lead? {
        db.readableDatabase.rawQuery("SELECT * FROM leads WHERE id = ?", arrayOf(id.toString())).use { cursor ->
            return if (cursor.moveToNext()) cursor.toLead() else null
        }
    }

    fun insertLead(name: String, phone: String?, city: String, niche: String, notes: String, source: String): Long {
        val values = ContentValues().apply {
            put("name", name.trim())
            put("channel", Channels.WA)
            phone?.takeIf { it.isNotBlank() }?.let { put("phone", it) }
            put("city", city.trim())
            put("niche", niche.trim())
            put("notes", notes.trim())
            put("source", source)
            put("status", LeadStatus.NEW)
            put("created_at", System.currentTimeMillis())
        }
        return db.writableDatabase.insert("leads", null, values)
    }

    fun setStatus(leadId: Long, status: String) {
        val values = ContentValues().apply { put("status", status) }
        db.writableDatabase.update("leads", values, "id = ?", arrayOf(leadId.toString()))
    }

    fun updateNotes(leadId: Long, notes: String) {
        val values = ContentValues().apply { put("notes", notes) }
        db.writableDatabase.update("leads", values, "id = ?", arrayOf(leadId.toString()))
    }

    fun markOutbound(leadId: Long, text: String, channel: String) {
        val now = System.currentTimeMillis()
        val dbw = db.writableDatabase
        dbw.beginTransaction()
        try {
            val message = ContentValues().apply {
                put("lead_id", leadId)
                put("direction", "out")
                put("text", text)
                put("channel", channel)
                put("created_at", now)
                put("status", "sent")
            }
            dbw.insert("messages", null, message)
            val lead = ContentValues().apply {
                put("last_out_at", now)
                put("next_follow_up_at", now + FOLLOW_UP_MS)
            }
            dbw.update("leads", lead, "id = ?", arrayOf(leadId.toString()))
            dbw.execSQL(
                "UPDATE leads SET status = CASE WHEN status = 'new' THEN 'contacted' ELSE status END WHERE id = ?",
                arrayOf(leadId),
            )
            dbw.setTransactionSuccessful()
        } finally {
            dbw.endTransaction()
        }
    }

    fun markInbound(leadId: Long, text: String, channel: String) {
        val now = System.currentTimeMillis()
        val dbw = db.writableDatabase
        dbw.beginTransaction()
        try {
            val message = ContentValues().apply {
                put("lead_id", leadId)
                put("direction", "in")
                put("text", text)
                put("channel", channel)
                put("created_at", now)
                put("status", "received")
            }
            dbw.insert("messages", null, message)
            val lead = ContentValues().apply { put("last_in_at", now) }
            dbw.update("leads", lead, "id = ?", arrayOf(leadId.toString()))
            // «Ответили» ставим только тем, кому мы уже писали: иначе личные
            // контакты из уведомлений попадают в статистику как лиды.
            dbw.execSQL(
                "UPDATE leads SET status = CASE " +
                    "WHEN last_out_at IS NOT NULL AND status IN ('new','contacted') THEN 'replied' " +
                    "ELSE status END WHERE id = ?",
                arrayOf(leadId),
            )
            dbw.setTransactionSuccessful()
        } finally {
            dbw.endTransaction()
        }
    }

    fun messages(leadId: Long, limit: Int = 80): List<ChatMessageRow> {
        db.readableDatabase.rawQuery(
            "SELECT * FROM messages WHERE lead_id = ? ORDER BY created_at DESC LIMIT ?",
            arrayOf(leadId.toString(), limit.toString()),
        ).use { cursor ->
            val result = ArrayList<ChatMessageRow>()
            while (cursor.moveToNext()) result += cursor.toMessageRow()
            result.reverse()
            return result
        }
    }

    fun findLeadByPhone(phoneDigits: String): Lead? {
        if (phoneDigits.length < 10) return null
        val tail = phoneDigits.takeLast(10)
        db.readableDatabase.rawQuery(
            "SELECT * FROM leads WHERE phone LIKE ? LIMIT 1",
            arrayOf("%$tail"),
        ).use { cursor ->
            return if (cursor.moveToNext()) cursor.toLead() else null
        }
    }

    fun findLeadByName(name: String): Lead? {
        if (name.isBlank()) return null
        db.readableDatabase.rawQuery(
            "SELECT * FROM leads WHERE name = ? LIMIT 1",
            arrayOf(name.trim()),
        ).use { cursor ->
            return if (cursor.moveToNext()) cursor.toLead() else null
        }
    }

    /**
     * Лиды для новой партии: без телефона не берём, а тех, кто уже попал
     * в сегодняшнюю партию, повторно не выбираем. Иначе вечерняя партия
     * собирала бы тех же людей, что и утренняя.
     */
    fun nextLeads(channel: String, limit: Int, day: String = todayKey()): List<Lead> {
        db.readableDatabase.rawQuery(
            """
            SELECT * FROM leads l
            WHERE l.channel = ? AND l.status = 'new' AND l.last_out_at IS NULL
              AND (l.channel = 'vk' OR (l.phone IS NOT NULL AND l.phone <> ''))
              AND NOT EXISTS (
                  SELECT 1 FROM batch_items bi
                  JOIN batches b ON b.id = bi.batch_id
                  WHERE bi.lead_id = l.id AND b.day = ?
              )
            ORDER BY l.created_at ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(channel, day, limit.toString()),
        ).use { cursor ->
            val result = ArrayList<Lead>()
            while (cursor.moveToNext()) result += cursor.toLead()
            return result
        }
    }

    fun followUps(now: Long = System.currentTimeMillis(), limit: Int = 20): List<FollowUp> {
        db.readableDatabase.rawQuery(
            "SELECT * FROM leads WHERE status IN ('contacted','replied') AND next_follow_up_at IS NOT NULL AND next_follow_up_at <= ? ORDER BY next_follow_up_at ASC LIMIT ?",
            arrayOf(now.toString(), limit.toString()),
        ).use { cursor ->
            val result = ArrayList<FollowUp>()
            while (cursor.moveToNext()) {
                val lead = cursor.toLead()
                result += FollowUp(lead, lead.nextFollowUpAt ?: now)
            }
            return result
        }
    }

    /** Журнал отправок: каждое ушедшее сообщение, свежие сверху. */
    fun outboundJournal(since: Long = 0L, limit: Int = 500): List<JournalRow> {
        db.readableDatabase.rawQuery(
            """
            SELECT m.created_at AS at, l.name AS name, m.channel AS channel, m.text AS text
            FROM messages m LEFT JOIN leads l ON l.id = m.lead_id
            WHERE m.direction = 'out' AND m.created_at >= ?
            ORDER BY m.created_at DESC LIMIT ?
            """.trimIndent(),
            arrayOf(since.toString(), limit.toString()),
        ).use { cursor ->
            val result = ArrayList<JournalRow>()
            while (cursor.moveToNext()) {
                result += JournalRow(
                    createdAt = cursor.getLong(0),
                    leadName = cursor.getString(1).orEmpty().ifBlank { "Без имени" },
                    channel = cursor.getString(2).orEmpty(),
                    text = cursor.getString(3).orEmpty(),
                )
            }
            return result
        }
    }

    /** Сегодняшние отправки для раздела «Журнал» в отчётах. */
    fun outboundToday(limit: Int = 60): List<JournalRow> =
        outboundJournal(startOfToday(), limit)

    fun counts(): SalesCounts {
        val db = db.readableDatabase
        fun count(sql: String, args: Array<String> = emptyArray()): Int =
            db.rawQuery(sql, args).use { c -> if (c.moveToNext()) c.getInt(0) else 0 }

        val startOfDay = startOfToday()
        return SalesCounts(
            total = count("SELECT COUNT(*) FROM leads"),
            free = count("SELECT COUNT(*) FROM leads WHERE status = 'new' AND phone IS NOT NULL AND phone <> ''"),
            contacted = count("SELECT COUNT(*) FROM leads WHERE status = 'contacted'"),
            replied = count("SELECT COUNT(*) FROM leads WHERE status = 'replied'"),
            working = count("SELECT COUNT(*) FROM leads WHERE status = 'working'"),
            refused = count("SELECT COUNT(*) FROM leads WHERE status = 'refused'"),
            pendingApprovals = count("SELECT COUNT(*) FROM approvals WHERE status = 'pending'"),
            sentToday = count("SELECT COUNT(*) FROM messages WHERE direction = 'out' AND created_at >= ?", arrayOf(startOfDay.toString())),
            repliesToday = count("SELECT COUNT(*) FROM messages WHERE direction = 'in' AND created_at >= ?", arrayOf(startOfDay.toString())),
        )
    }

    // ---------- Импорт и экспорт ----------

    fun importFrom(uri: Uri): ImportResult {
        val text = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: return ImportResult(0, 0)
        return importJson(text)
    }

    fun importJson(text: String): ImportResult {
        val root = try {
            JSONArray(text.trim())
        } catch (e: Exception) {
            throw IllegalArgumentException("Это не похоже на JSON-массив лидов.")
        }
        val existing = existingPhones().toMutableSet()
        var added = 0
        var skipped = 0
        val dbw = db.writableDatabase
        dbw.beginTransaction()
        try {
            for (i in 0 until root.length()) {
                val obj = root.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) {
                    skipped++
                    continue
                }
                val rawPhone = firstPhone(obj)
                val phone = PhoneUtils.normalize(rawPhone)
                if (phone == null) {
                    skipped++
                    continue
                }
                if (phone in existing) {
                    skipped++
                    continue
                }
                val site = firstString(obj, "site")
                val niche = obj.optString("rub").ifBlank {
                    obj.optString("text").split("|").getOrNull(1)?.trim().orEmpty()
                }
                val values = ContentValues().apply {
                    put("name", name)
                    put("channel", Channels.WA)
                    put("phone", phone)
                    put("city", obj.optString("city").trim())
                    put("niche", niche)
                    put("site", site)
                    put("source", "import")
                    put("status", LeadStatus.NEW)
                    put("created_at", System.currentTimeMillis())
                }
                dbw.insert("leads", null, values)
                existing += phone
                added++
            }
            dbw.setTransactionSuccessful()
        } finally {
            dbw.endTransaction()
        }
        return ImportResult(added, skipped)
    }

    private fun existingPhones(): List<String> {
        db.readableDatabase.rawQuery("SELECT phone FROM leads WHERE phone IS NOT NULL", null).use { c ->
            val list = ArrayList<String>()
            while (c.moveToNext()) list += c.getString(0)
            return list
        }
    }

    private fun firstPhone(obj: JSONObject): String {
        val arr = obj.optJSONArray("phones")
        if (arr != null && arr.length() > 0) return arr.optString(0)
        val single = obj.optString("phone")
        return single.split("/", ",", ";").firstOrNull()?.trim().orEmpty()
    }

    private fun firstString(obj: JSONObject, key: String): String {
        val arr = obj.optJSONArray(key)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i)
                if (value.isNotBlank()) return value
            }
            return ""
        }
        return obj.optString(key).trim()
    }

    fun exportTo(uri: Uri) {
        val arr = JSONArray()
        db.readableDatabase.rawQuery("SELECT * FROM leads ORDER BY created_at ASC", null).use { cursor ->
            while (cursor.moveToNext()) {
                val lead = cursor.toLead()
                arr.put(
                    JSONObject().apply {
                        put("name", lead.name)
                        put("channel", lead.channel)
                        put("phone", lead.phone ?: "")
                        put("city", lead.city)
                        put("niche", lead.niche)
                        put("site", lead.site)
                        put("address", lead.address)
                        put("status", lead.status)
                        put("notes", lead.notes)
                        put("last_out_at", lead.lastOutAt ?: 0)
                        put("next_follow_up_at", lead.nextFollowUpAt ?: 0)
                    },
                )
            }
        }
        appContext.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(arr.toString(2).toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("Не смогла записать файл.")
    }

    /** Таблица для Google Таблиц и Excel: CSV с BOM, чтобы кириллица не ломалась. */
    fun exportCsvTo(uri: Uri) {
        val out = StringBuilder()
        out.append('\uFEFF')
        out.append(
            "name,channel,phone,city,niche,site,address,status,notes,last_out,next_follow_up\n",
        )
        db.readableDatabase.rawQuery("SELECT * FROM leads ORDER BY created_at ASC", null).use { cursor ->
            while (cursor.moveToNext()) {
                val lead = cursor.toLead()
                val phone = lead.phone.orEmpty()
                val row = listOf(
                    lead.name,
                    lead.channel,
                    if (phone.isNotBlank()) "'$phone" else "",
                    lead.city,
                    lead.niche,
                    lead.site,
                    lead.address,
                    lead.status,
                    lead.notes,
                    dateCell(lead.lastOutAt),
                    dateCell(lead.nextFollowUpAt),
                )
                out.append(row.joinToString(",") { csvCell(it) }).append('\n')
            }
        }
        appContext.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(out.toString().toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("Не смогла записать таблицу.")
    }

    private fun csvCell(value: String): String {
        val safe = if (value.isNotEmpty() && value.first() in "=+-@") "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    private fun dateCell(value: Long?): String {
        if (value == null || value == 0L) return ""
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(value))
    }

    // ---------- Партии ----------

    fun latestBatch(): Batch? {
        db.readableDatabase.rawQuery("SELECT * FROM batches ORDER BY created_at DESC LIMIT 1", null).use { cursor ->
            return if (cursor.moveToNext()) cursor.toBatch() else null
        }
    }

    fun batchItems(batchId: Long): List<BatchItem> {
        db.readableDatabase.rawQuery(
            """
            SELECT bi.*, l.name AS lead_name, l.phone AS lead_phone, l.channel AS lead_channel
            FROM batch_items bi JOIN leads l ON l.id = bi.lead_id
            WHERE bi.batch_id = ?
            ORDER BY bi.id ASC
            """.trimIndent(),
            arrayOf(batchId.toString()),
        ).use { cursor ->
            val result = ArrayList<BatchItem>()
            while (cursor.moveToNext()) result += cursor.toBatchItem()
            return result
        }
    }

    /**
     * Одна партия на день: повторный сбор дописывает сообщения в тот же батч,
     * а не создаёт новый, который потом прячет утренние тексты.
     */
    fun createBatch(day: String, messages: List<PlannedMessage>): Long {
        val dbw = db.writableDatabase
        dbw.beginTransaction()
        try {
            val existing = batchForDay(day)
            val batchId = existing?.id ?: dbw.insert(
                "batches",
                null,
                ContentValues().apply {
                    put("day", day)
                    put("created_at", System.currentTimeMillis())
                    put("status", "planned")
                },
            )
            for (message in messages) {
                val values = ContentValues().apply {
                    put("batch_id", batchId)
                    put("lead_id", message.leadId)
                    put("text", message.text)
                    put("status", "pending")
                }
                dbw.insert("batch_items", null, values)
            }
            dbw.setTransactionSuccessful()
            return batchId
        } finally {
            dbw.endTransaction()
        }
    }

    private fun batchForDay(day: String): Batch? {
        db.readableDatabase.rawQuery(
            "SELECT * FROM batches WHERE day = ? ORDER BY created_at DESC LIMIT 1",
            arrayOf(day),
        ).use { cursor ->
            return if (cursor.moveToNext()) cursor.toBatch() else null
        }
    }

    fun updateBatchItem(itemId: Long, status: String, text: String? = null) {
        val values = ContentValues().apply {
            put("status", status)
            if (status == "sent") put("sent_at", System.currentTimeMillis())
            text?.let { put("text", it) }
        }
        db.writableDatabase.update("batch_items", values, "id = ?", arrayOf(itemId.toString()))
    }

    fun setBatchStatus(batchId: Long, status: String) {
        val values = ContentValues().apply { put("status", status) }
        db.writableDatabase.update("batches", values, "id = ?", arrayOf(batchId.toString()))
    }

    fun markFollowedUp(leadId: Long) {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("next_follow_up_at", now + FOLLOW_UP_MS)
            put("last_out_at", now)
        }
        db.writableDatabase.update("leads", values, "id = ?", arrayOf(leadId.toString()))
    }

    /** Отложить второй заход, не выдавая его за отправленное сообщение. */
    fun postponeFollowUp(leadId: Long, now: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("next_follow_up_at", now + FOLLOW_UP_MS)
        }
        db.writableDatabase.update("leads", values, "id = ?", arrayOf(leadId.toString()))
    }

    // ---------- Утверждения ----------

    fun addApproval(leadId: Long, draft: String, reason: String): Long {
        val values = ContentValues().apply {
            put("lead_id", leadId)
            put("draft", draft)
            put("reason", reason)
            put("created_at", System.currentTimeMillis())
            put("status", "pending")
        }
        return db.writableDatabase.insert("approvals", null, values)
    }

    /** Есть ли по лиду уже черновик, который ждёт решения: второй раз не плодим. */
    fun hasPendingApproval(leadId: Long): Boolean {
        db.readableDatabase.rawQuery(
            "SELECT 1 FROM approvals WHERE lead_id = ? AND status = 'pending' LIMIT 1",
            arrayOf(leadId.toString()),
        ).use { cursor ->
            return cursor.moveToNext()
        }
    }

    fun pendingApprovals(): List<Approval> {
        db.readableDatabase.rawQuery(
            """
            SELECT a.*, l.name AS lead_name, l.phone AS lead_phone, l.channel AS lead_channel
            FROM approvals a JOIN leads l ON l.id = a.lead_id
            WHERE a.status = 'pending'
            ORDER BY a.created_at DESC LIMIT 50
            """.trimIndent(),
            null,
        ).use { cursor ->
            val result = ArrayList<Approval>()
            while (cursor.moveToNext()) result += cursor.toApproval()
            return result
        }
    }

    fun setApprovalStatus(id: Long, status: String) {
        val values = ContentValues().apply { put("status", status) }
        db.writableDatabase.update("approvals", values, "id = ?", arrayOf(id.toString()))
    }

    // ---------- Даты ----------

    fun startOfToday(): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    // ---------- Маппинг ----------

    private fun Cursor.toLead(): Lead = Lead(
        id = getLong(getColumnIndexOrThrow("id")),
        name = getString(getColumnIndexOrThrow("name")),
        channel = getString(getColumnIndexOrThrow("channel")),
        phone = getStringOrNull("phone"),
        vkRef = getStringOrNull("vk_ref"),
        niche = getString(getColumnIndexOrThrow("niche")),
        city = getString(getColumnIndexOrThrow("city")),
        address = getString(getColumnIndexOrThrow("address")),
        site = getString(getColumnIndexOrThrow("site")),
        status = getString(getColumnIndexOrThrow("status")),
        notes = getString(getColumnIndexOrThrow("notes")),
        source = getString(getColumnIndexOrThrow("source")),
        lastOutAt = getLongOrNull("last_out_at"),
        lastInAt = getLongOrNull("last_in_at"),
        nextFollowUpAt = getLongOrNull("next_follow_up_at"),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
    )

    private fun Cursor.toMessageRow(): ChatMessageRow = ChatMessageRow(
        id = getLong(getColumnIndexOrThrow("id")),
        leadId = getLong(getColumnIndexOrThrow("lead_id")),
        direction = getString(getColumnIndexOrThrow("direction")),
        text = getString(getColumnIndexOrThrow("text")),
        channel = getString(getColumnIndexOrThrow("channel")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        status = getString(getColumnIndexOrThrow("status")),
    )

    private fun Cursor.toBatch(): Batch = Batch(
        id = getLong(getColumnIndexOrThrow("id")),
        day = getString(getColumnIndexOrThrow("day")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        status = getString(getColumnIndexOrThrow("status")),
    )

    private fun Cursor.toBatchItem(): BatchItem = BatchItem(
        id = getLong(getColumnIndexOrThrow("id")),
        batchId = getLong(getColumnIndexOrThrow("batch_id")),
        leadId = getLong(getColumnIndexOrThrow("lead_id")),
        text = getString(getColumnIndexOrThrow("text")),
        status = getString(getColumnIndexOrThrow("status")),
        sentAt = getLongOrNull("sent_at"),
        leadName = getString(getColumnIndexOrThrow("lead_name")),
        leadPhone = getStringOrNull("lead_phone"),
        leadChannel = getString(getColumnIndexOrThrow("lead_channel")),
    )

    private fun Cursor.toApproval(): Approval = Approval(
        id = getLong(getColumnIndexOrThrow("id")),
        leadId = getLong(getColumnIndexOrThrow("lead_id")),
        draft = getString(getColumnIndexOrThrow("draft")),
        reason = getString(getColumnIndexOrThrow("reason")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        status = getString(getColumnIndexOrThrow("status")),
        leadName = getString(getColumnIndexOrThrow("lead_name")),
        leadPhone = getStringOrNull("lead_phone"),
        leadChannel = getString(getColumnIndexOrThrow("lead_channel")),
    )

    private fun Cursor.getStringOrNull(column: String): String? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getString(index)
    }

    private fun Cursor.getLongOrNull(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }

    companion object {
        const val FOLLOW_UP_MS = 3L * 24 * 60 * 60 * 1000
    }
}
