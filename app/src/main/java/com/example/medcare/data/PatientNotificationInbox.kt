package com.example.medcare.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.example.medcare.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PatientNotification(
    val eventId: Long,
    val receivedAt: Long,
    val isRead: Boolean
)

class PatientNotificationInbox(private val database: MedCareDatabase) {
    fun recordResult(source: String, accountId: Long, eventId: Long, receivedAt: Long = System.currentTimeMillis()) {
        require(source.isNotBlank() && accountId > 0 && eventId > 0)
        val db = database.writableDatabase
        db.beginTransaction()
        val inserted: Long
        try {
            inserted = db.insertWithOnConflict(
                "patient_notifications",
                null,
                ContentValues().apply {
                    put("source", source)
                    put("account_id", accountId)
                    put("event_id", eventId)
                    put("received_at", receivedAt)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
            if (inserted != -1L) {
                db.execSQL(
                    """
                    DELETE FROM patient_notifications
                    WHERE source = ? AND account_id = ? AND event_id NOT IN (
                        SELECT event_id FROM patient_notifications
                        WHERE source = ? AND account_id = ?
                        ORDER BY received_at DESC, event_id DESC LIMIT 100
                    )
                    """.trimIndent(),
                    arrayOf<Any>(source, accountId, source, accountId)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (inserted != -1L) changes.update { it + 1 }
    }

    fun list(source: String, accountId: Long): List<PatientNotification> =
        database.readableDatabase.query(
            "patient_notifications",
            arrayOf("event_id", "received_at", "is_read"),
            "source = ? AND account_id = ?",
            arrayOf(source, accountId.toString()),
            null,
            null,
            "received_at DESC, event_id DESC"
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(PatientNotification(cursor.getLong(0), cursor.getLong(1), cursor.getInt(2) != 0))
                }
            }
        }

    fun markRead(source: String, accountId: Long, eventIds: List<Long>) {
        val db = database.writableDatabase
        var updated = 0
        db.beginTransaction()
        try {
            eventIds.forEach { eventId ->
                updated += db.update(
                    "patient_notifications",
                    ContentValues().apply { put("is_read", 1) },
                    "source = ? AND account_id = ? AND event_id = ? AND is_read = 0",
                    arrayOf(source, accountId.toString(), eventId.toString())
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (updated > 0) changes.update { it + 1 }
    }

    companion object {
        private val changes = MutableStateFlow(0L)
        val revision = changes.asStateFlow()

        fun source(isDemo: Boolean): String =
            if (isDemo) "demo" else "api:${BuildConfig.MEDCARE_API_BASE_URL.trimEnd('/')}"
    }
}
