package com.example.medcare.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class MedicationReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val accountId = intent.getLongExtra("account_id", -1L)
        val prescriptionId = intent.getLongExtra("prescription_id", -1L)
        val minuteOfDay = intent.getIntExtra("minute_of_day", -1)
        if (accountId <= 0L || prescriptionId <= 0L || minuteOfDay !in 0..1439) return

        val reminder = MedicationReminderManager.find(
            context,
            accountId,
            prescriptionId,
            minuteOfDay
        ) ?: return

        val notificationId =
            "${reminder.accountId}:${reminder.prescriptionId}:${reminder.minuteOfDay}".hashCode()
        MedicationReminderManager.scheduleNext(context, reminder)
        NotificationHelper.sendMedicationReminder(
            context = context,
            title = "Đến giờ uống thuốc",
            message = "Đã đến giờ uống ${reminder.medicine}.",
            notificationId = notificationId
        )
    }
}
