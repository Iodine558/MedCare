package com.example.medcare.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.database.sqlite.SQLiteDatabase
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class MedicationReminder(
    val accountId: Long,
    val prescriptionId: Long,
    val medicine: String,
    val minuteOfDay: Int
)

object MedicationReminderManager {
    private const val ACTION_MEDICATION_REMINDER = "com.example.medcare.MEDICATION_REMINDER"

    fun getForAccount(context: Context, accountId: Long): List<MedicationReminder> {
        val reminders = mutableListOf<MedicationReminder>()
        MedCareDatabase.getInstance(context).readableDatabase.query(
            "medication_reminders",
            arrayOf("account_id", "prescription_id", "medicine", "minute_of_day"),
            "account_id = ?",
            arrayOf(accountId.toString()),
            null,
            null,
            "prescription_id, minute_of_day"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                reminders.add(
                    MedicationReminder(
                        accountId = cursor.getLong(0),
                        prescriptionId = cursor.getLong(1),
                        medicine = cursor.getString(2),
                        minuteOfDay = cursor.getInt(3)
                    )
                )
            }
        }
        return reminders
    }

    fun add(
        context: Context,
        accountId: Long,
        prescriptionId: Long,
        medicine: String,
        minuteOfDay: Int
    ): Boolean {
        require(accountId > 0L)
        require(prescriptionId > 0L)
        require(minuteOfDay in 0..1439)

        val reminder = MedicationReminder(accountId, prescriptionId, medicine, minuteOfDay)
        val inserted = MedCareDatabase.getInstance(context).writableDatabase.insertWithOnConflict(
            "medication_reminders",
            null,
            ContentValues().apply {
                put("account_id", accountId)
                put("prescription_id", prescriptionId)
                put("medicine", medicine)
                put("minute_of_day", minuteOfDay)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
        if (inserted == -1L) return false
        scheduleNext(context, reminder)
        return true
    }

    fun remove(context: Context, reminder: MedicationReminder): Boolean {
        val deleted = MedCareDatabase.getInstance(context).writableDatabase.delete(
            "medication_reminders",
            "account_id = ? AND prescription_id = ? AND minute_of_day = ?",
            arrayOf(
                reminder.accountId.toString(),
                reminder.prescriptionId.toString(),
                reminder.minuteOfDay.toString()
            )
        )
        if (deleted == 0) return false
        cancel(context, reminder)
        return true
    }

    fun find(
        context: Context,
        accountId: Long,
        prescriptionId: Long,
        minuteOfDay: Int
    ): MedicationReminder? {
        return MedCareDatabase.getInstance(context).readableDatabase.query(
            "medication_reminders",
            arrayOf("account_id", "prescription_id", "medicine", "minute_of_day"),
            "account_id = ? AND prescription_id = ? AND minute_of_day = ?",
            arrayOf(accountId.toString(), prescriptionId.toString(), minuteOfDay.toString()),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst()) {
                null
            } else {
                MedicationReminder(
                    accountId = cursor.getLong(0),
                    prescriptionId = cursor.getLong(1),
                    medicine = cursor.getString(2),
                    minuteOfDay = cursor.getInt(3)
                )
            }
        }
    }

    fun scheduleAll(context: Context) {
        getAll(context).forEach { scheduleNext(context, it) }
    }

    fun scheduleNext(context: Context, reminder: MedicationReminder) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            nextMedicationReminderTriggerAt(System.currentTimeMillis(), reminder.minuteOfDay),
            pendingIntent(context, reminder)
        )
    }

    private fun getAll(context: Context): List<MedicationReminder> {
        val reminders = mutableListOf<MedicationReminder>()
        MedCareDatabase.getInstance(context).readableDatabase.query(
            "medication_reminders",
            arrayOf("account_id", "prescription_id", "medicine", "minute_of_day"),
            null,
            null,
            null,
            null,
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                reminders.add(
                    MedicationReminder(
                        accountId = cursor.getLong(0),
                        prescriptionId = cursor.getLong(1),
                        medicine = cursor.getString(2),
                        minuteOfDay = cursor.getInt(3)
                    )
                )
            }
        }
        return reminders
    }

    private fun cancel(context: Context, reminder: MedicationReminder) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context, reminder))
    }

    private fun pendingIntent(context: Context, reminder: MedicationReminder): PendingIntent {
        val intent = Intent(context, MedicationReminderReceiver::class.java).apply {
            action = ACTION_MEDICATION_REMINDER
            data = Uri.parse(
                "medcare-reminder://${reminder.accountId}/${reminder.prescriptionId}/${reminder.minuteOfDay}"
            )
            putExtra("account_id", reminder.accountId)
            putExtra("prescription_id", reminder.prescriptionId)
            putExtra("minute_of_day", reminder.minuteOfDay)
        }
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

internal fun nextMedicationReminderTriggerAt(
    nowMillis: Long,
    minuteOfDay: Int,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    require(minuteOfDay in 0..1439)
    val now = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
    val next = (now.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        set(Calendar.MINUTE, minuteOfDay % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
    }
    return next.timeInMillis
}

fun formatMedicationReminderTime(minuteOfDay: Int): String =
    "%02d:%02d".format(Locale.getDefault(), minuteOfDay / 60, minuteOfDay % 60)
