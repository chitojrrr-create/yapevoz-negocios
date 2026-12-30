package com.yapevoz.negocios

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

enum class DateFilter { ALL, TODAY, YESTERDAY, THIS_MONTH }

data class YapeRecord(
    val id: Long,
    val dedupKey: String,
    val senderName: String,
    val amountCents: Long,
    val securityCode: String?,
    val rawText: String,
    val timestampMs: Long,
    val voided: Boolean,
    val isTest: Boolean
)

data class PeriodSummary(
    val count: Int,
    val totalCents: Long
)

data class QueuedOwnerEvent(
    val id: Long,
    val payloadJson: String,
    val summary: String,
    val createdAtMs: Long,
    val attempts: Int
)

class PaymentDatabase(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "yapevoz_history.db"
        private const val DB_VERSION = 1

        private const val T_PAYMENTS = "payments"
        private const val T_QUEUE = "owner_queue"

        @Volatile
        private var instance: PaymentDatabase? = null

        fun getInstance(ctx: Context): PaymentDatabase {
            return instance ?: synchronized(this) {
                instance ?: PaymentDatabase(ctx.applicationContext).also { instance = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $T_PAYMENTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dedup_key TEXT,
                sender_name TEXT NOT NULL,
                amount_cents INTEGER NOT NULL,
                security_code TEXT,
                raw_text TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                voided INTEGER NOT NULL DEFAULT 0,
                is_test INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_payments_ts ON $T_PAYMENTS(timestamp_ms DESC)")
        db.execSQL(
            """
            CREATE TABLE $T_QUEUE (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                payload_json TEXT NOT NULL,
                summary TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    }

    fun isDuplicatePayment(dedupKey: String, windowMs: Long = 30_000L): Boolean {
        val cutoff = System.currentTimeMillis() - windowMs
        readableDatabase.rawQuery(
            "SELECT COUNT(1) FROM $T_PAYMENTS WHERE dedup_key = ? AND timestamp_ms >= ?",
            arrayOf(dedupKey, cutoff.toString())
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) > 0 else false
        }
    }

    fun insertPayment(
        dedupKey: String,
        senderName: String,
        amountCents: Long,
        securityCode: String?,
        rawText: String,
        timestampMs: Long,
        isTest: Boolean = false
    ): Long {
        val cv = ContentValues().apply {
            put("dedup_key", dedupKey)
            put("sender_name", senderName)
            put("amount_cents", amountCents)
            put("security_code", securityCode)
            put("raw_text", rawText)
            put("timestamp_ms", timestampMs)
            put("voided", 0)
            put("is_test", if (isTest) 1 else 0)
        }
        return writableDatabase.insert(T_PAYMENTS, null, cv)
    }

    fun getPaymentById(id: Long): YapeRecord? {
        readableDatabase.rawQuery(
            "SELECT id, dedup_key, sender_name, amount_cents, security_code, raw_text, timestamp_ms, voided, is_test FROM $T_PAYMENTS WHERE id = ?",
            arrayOf(id.toString())
        ).use { c ->
            if (!c.moveToFirst()) return null
            return rowToRecord(c)
        }
    }

    fun getLastActivePayment(): YapeRecord? {
        readableDatabase.rawQuery(
            "SELECT id, dedup_key, sender_name, amount_cents, security_code, raw_text, timestamp_ms, voided, is_test FROM $T_PAYMENTS WHERE voided = 0 ORDER BY timestamp_ms DESC, id DESC LIMIT 1",
            null
        ).use { c ->
            if (!c.moveToFirst()) return null
            return rowToRecord(c)
        }
    }

    fun getSummarySince(startMs: Long, endMs: Long = Long.MAX_VALUE): PeriodSummary {
        readableDatabase.rawQuery(
            "SELECT COUNT(1), COALESCE(SUM(amount_cents), 0) FROM $T_PAYMENTS WHERE voided = 0 AND timestamp_ms >= ? AND timestamp_ms < ?",
            arrayOf(startMs.toString(), endMs.toString())
        ).use { c ->
            return if (c.moveToFirst()) {
                PeriodSummary(c.getInt(0), c.getLong(1))
            } else {
                PeriodSummary(0, 0L)
            }
        }
    }

    fun getPayments(filter: DateFilter, query: String): List<YapeRecord> {
        val (startMs, endMs) = when (filter) {
            DateFilter.ALL -> 0L to Long.MAX_VALUE
            DateFilter.TODAY -> Formatters.startOfTodayMs() to Long.MAX_VALUE
            DateFilter.YESTERDAY -> Formatters.startOfYesterdayMs() to Formatters.startOfTodayMs()
            DateFilter.THIS_MONTH -> Formatters.startOfMonthMs() to Long.MAX_VALUE
        }
        val list = mutableListOf<YapeRecord>()
        readableDatabase.rawQuery(
            "SELECT id, dedup_key, sender_name, amount_cents, security_code, raw_text, timestamp_ms, voided, is_test FROM $T_PAYMENTS WHERE timestamp_ms >= ? AND timestamp_ms < ? ORDER BY timestamp_ms DESC, id DESC",
            arrayOf(startMs.toString(), endMs.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(rowToRecord(c))
            }
        }
        val q = query.trim().lowercase()
        if (q.isEmpty()) return list
        return list.filter { r ->
            r.senderName.lowercase().contains(q) ||
                Formatters.formatMoney(r.amountCents).lowercase().contains(q) ||
                Formatters.formatDate(r.timestampMs).contains(q) ||
                (r.securityCode?.contains(q) == true)
        }
    }

    fun setVoided(id: Long, voided: Boolean) {
        val cv = ContentValues().apply { put("voided", if (voided) 1 else 0) }
        writableDatabase.update(T_PAYMENTS, cv, "id = ?", arrayOf(id.toString()))
    }

    fun deletePayment(id: Long) {
        writableDatabase.delete(T_PAYMENTS, "id = ?", arrayOf(id.toString()))
    }

    fun clearAllPayments() {
        writableDatabase.delete(T_PAYMENTS, null, null)
    }

    fun enqueueOwnerEvent(payloadJson: String, summary: String): Long {
        val cv = ContentValues().apply {
            put("payload_json", payloadJson)
            put("summary", summary)
            put("created_at_ms", System.currentTimeMillis())
            put("attempts", 0)
        }
        return writableDatabase.insert(T_QUEUE, null, cv)
    }

    fun getPendingOwnerEvents(): List<QueuedOwnerEvent> {
        val list = mutableListOf<QueuedOwnerEvent>()
        readableDatabase.rawQuery(
            "SELECT id, payload_json, summary, created_at_ms, attempts FROM $T_QUEUE ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    QueuedOwnerEvent(
                        id = c.getLong(0),
                        payloadJson = c.getString(1),
                        summary = c.getString(2),
                        createdAtMs = c.getLong(3),
                        attempts = c.getInt(4)
                    )
                )
            }
        }
        return list
    }

    fun getPendingOwnerCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(1) FROM $T_QUEUE", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun markQueueAttempt(id: Long, attempts: Int) {
        val cv = ContentValues().apply { put("attempts", attempts) }
        writableDatabase.update(T_QUEUE, cv, "id = ?", arrayOf(id.toString()))
    }

    fun removeQueuedOwnerEvent(id: Long) {
        writableDatabase.delete(T_QUEUE, "id = ?", arrayOf(id.toString()))
    }

    private fun rowToRecord(c: Cursor): YapeRecord {
        return YapeRecord(
            id = c.getLong(0),
            dedupKey = c.getString(1) ?: "",
            senderName = c.getString(2),
            amountCents = c.getLong(3),
            securityCode = c.getString(4),
            rawText = c.getString(5),
            timestampMs = c.getLong(6),
            voided = c.getInt(7) == 1,
            isTest = c.getInt(8) == 1
        )
    }
}
