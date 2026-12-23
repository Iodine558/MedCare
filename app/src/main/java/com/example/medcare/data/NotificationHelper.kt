package com.example.medcare.data
import android.app.NotificationChannel
import android.app.NotificationManager
import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.medcare.MainActivity

object NotificationHelper {
    private const val CHANNEL_ID = "medcare_reminders_channel"
    private const val CHANNEL_NAME = "Nhắc lịch & Thuốc MedCare"
    private const val DOCTOR_CHANNEL_ID = "doctor_bookings"
    const val OPEN_DOCTOR_NOTIFICATIONS = "com.example.medcare.OPEN_DOCTOR_NOTIFICATIONS"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Kênh thông báo nhắc lịch khám bệnh và lịch uống thuốc"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    @Suppress("MissingPermission")
    fun sendDoctorBooking(context: Context, eventId: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                DOCTOR_CHANNEL_ID,
                "Lịch khám mới",
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Thông báo khi bệnh nhân đặt lịch khám" }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN_DOCTOR_NOTIFICATIONS
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, DOCTOR_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Có lịch khám mới")
            .setContentText("Bệnh nhân vừa đặt lịch. Mở MedCare để xem chi tiết.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        notifications.notify("${PushNotifications.DOCTOR_NOTIFICATION_TAG}$eventId", 0, notification)
    }

    @Suppress("MissingPermission")
    fun sendSystemNotification(context: Context, title: String, message: String): String {
        return try {
            createNotificationChannel(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)

            val notificationId = (System.currentTimeMillis() % 10000).toInt()
            manager.notify(notificationId, builder.build())
            "Đã gửi thông báo hệ thống thành công (ID: $notificationId)"
        } catch (e: Exception) {
            "Mô phỏng thông báo: $title - $message (Lỗi thiết bị: ${e.message})"
        }
    }

    @Suppress("MissingPermission")
    fun sendMedicationReminder(
        context: Context,
        title: String,
        message: String,
        notificationId: Int
    ) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return

        createNotificationChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        notifications.notify(notificationId, notification)
    }

    @Suppress("MissingPermission")
    fun sendConsultationResult(context: Context, eventId: Long) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        createNotificationChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Kết quả tư vấn đã có")
            .setContentText("Xem kết quả tư vấn mới trong MedCare.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        val notificationManager = NotificationManagerCompat.from(context)
        if (notificationManager.areNotificationsEnabled()) {
            notificationManager.notify(
                "consultation_result",
                eventId.toInt(),
                notification
            )
        }
    }
}
