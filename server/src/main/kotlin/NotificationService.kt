package com.example

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingException
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import kotlinx.serialization.Serializable
import org.slf4j.Logger
import java.sql.Connection
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Serializable
data class NotificationDeviceRequest(val token: String)

class NotificationService(
    private val database: Database,
    private val log: Logger,
    val enabled: Boolean = System.getenv("MEDCARE_FCM_ENABLED").equals("true", ignoreCase = true)
) : AutoCloseable {
    private val worker = Executors.newSingleThreadScheduledExecutor()

    fun registerDevice(accountId: Long, token: String) {
        require(token.length <= 1024)
        database.transaction { connection ->
            connection.prepareStatement(
                "DELETE FROM dbo.notification_deliveries WHERE device_token = ? AND account_id <> ?"
            ).use { it.setString(1, token); it.setLong(2, accountId); it.executeUpdate() }
            connection.prepareStatement(
                "DELETE FROM dbo.doctor_booking_deliveries WHERE device_token = ? AND account_id <> ?"
            ).use { it.setString(1, token); it.setLong(2, accountId); it.executeUpdate() }
            connection.prepareStatement(
                """
                INSERT INTO dbo.notification_devices (token, account_id, updated_at)
                VALUES (?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (token) DO UPDATE SET account_id = EXCLUDED.account_id, updated_at = CURRENT_TIMESTAMP
                """.trimIndent()
            ).use { it.setString(1, token); it.setLong(2, accountId); it.executeUpdate() }
        }
    }

    fun unregisterDevice(accountId: Long, token: String) {
        database.query { connection ->
            connection.prepareStatement(
                "DELETE FROM dbo.notification_devices WHERE account_id = ? AND token = ?"
            ).use { it.setLong(1, accountId); it.setString(2, token); it.executeUpdate() }
        }
    }

    fun enqueueConsultationResult(connection: Connection, patientId: Long, encounterId: Long) {
        if (!enabled) return
        connection.prepareStatement(
            """
            INSERT INTO dbo.notification_deliveries (encounter_id, account_id, device_token)
            SELECT ?, p.account_id, d.token
            FROM dbo.patients p
            JOIN dbo.notification_devices d ON d.account_id = p.account_id
            WHERE p.id = ?
            ON CONFLICT (encounter_id, device_token) DO NOTHING
            """.trimIndent()
        ).use { it.setLong(1, encounterId); it.setLong(2, patientId); it.executeUpdate() }
    }

    fun recordDoctorBooking(connection: Connection, appointmentId: Long, doctorId: Long) {
        val notificationId = connection.generatedId(
            """
            INSERT INTO dbo.doctor_booking_notifications (appointment_id, account_id)
            SELECT ?, account_id FROM dbo.doctors WHERE id = ?
            """.trimIndent()
        ) { it.setLong(1, appointmentId); it.setLong(2, doctorId) }
        if (!enabled) return
        connection.prepareStatement(
            """
            INSERT INTO dbo.doctor_booking_deliveries (notification_id, account_id, device_token)
            SELECT n.id, n.account_id, d.token
            FROM dbo.doctor_booking_notifications n
            JOIN dbo.notification_devices d ON d.account_id = n.account_id
            WHERE n.id = ?
            ON CONFLICT (notification_id, device_token) DO NOTHING
            """.trimIndent()
        ).use { it.setLong(1, notificationId); it.executeUpdate() }
    }

    @Volatile
    private var messaging: FirebaseMessaging? = null

    /** Gọi bệnh nhân quay lại. Tin hết hạn cùng đồng hồ nên không cần gửi lại nếu lỗi. */
    fun sendQueueAbsence(appointmentId: Long, absentUntil: Long, roomName: String) {
        val sender = messaging ?: return
        worker.execute {
            try {
                val targets = database.query { connection ->
                    connection.select(
                        """
                        SELECT d.token, d.account_id FROM dbo.notification_devices d
                        JOIN dbo.patients p ON p.account_id = d.account_id
                        JOIN dbo.appointments a ON a.patient_id = p.id WHERE a.id = ?
                        """.trimIndent(), appointmentId
                    ) { it.getString(1) to it.getLong(2) }
                }
                targets.forEach { (token, accountId) ->
                    sender.send(
                        Message.builder().setToken(token)
                            .setAndroidConfig(
                                AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH)
                                    .setTtl((absentUntil - System.currentTimeMillis()).coerceAtLeast(0)).build()
                            )
                            .putData("type", "queue_absent")
                            .putData("account_id", accountId.toString())
                            .putData("event_id", appointmentId.toString())
                            .putData("absent_until", absentUntil.toString())
                            .putData("room_name", roomName)
                            .build()
                    )
                }
            } catch (error: Exception) {
                log.warn("Queue absence push failed", error)
            }
        }
    }

    fun start() {
        if (!enabled) {
            log.info("FCM delivery is disabled")
            return
        }
        val options = FirebaseOptions.builder()
            .setCredentials(GoogleCredentials.getApplicationDefault())
            .build()
        val app = FirebaseApp.initializeApp(options, "medcare-notifications")
        val messaging = FirebaseMessaging.getInstance(app)
        this.messaging = messaging
        worker.scheduleWithFixedDelay({
            try {
                for (i in 0 until 100) {
                    if (!deliverOne(messaging)) break
                }
                for (i in 0 until 100) {
                    if (!deliverDoctorBooking(messaging)) break
                }
            } catch (error: Exception) {
                log.error("Notification delivery failed; it will be retried", error)
            }
        }, 0, 30, TimeUnit.SECONDS)
    }

    private fun deliverDoctorBooking(messaging: FirebaseMessaging): Boolean = database.transaction { connection ->
        val delivery = connection.prepareStatement(
            """
            SELECT q.notification_id, q.account_id, q.device_token
            FROM dbo.doctor_booking_deliveries q
            JOIN dbo.notification_devices d ON d.token = q.device_token AND d.account_id = q.account_id
            WHERE q.delivered_at IS NULL AND q.next_attempt_at <= CURRENT_TIMESTAMP
            ORDER BY q.next_attempt_at
            FOR UPDATE OF q SKIP LOCKED LIMIT 1
            """.trimIndent()
        ).use { statement ->
            statement.executeQuery().use { result ->
                if (!result.next()) null else Triple(result.getLong(1), result.getLong(2), result.getString(3))
            }
        } ?: return@transaction false
        val (notificationId, accountId, token) = delivery
        val message = Message.builder()
            .setToken(token)
            .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
            .putData("type", "doctor_booking")
            .putData("account_id", accountId.toString())
            .putData("event_id", notificationId.toString())
            .build()
        try {
            messaging.send(message)
            connection.prepareStatement(
                "UPDATE dbo.doctor_booking_deliveries SET delivered_at = CURRENT_TIMESTAMP WHERE notification_id = ? AND device_token = ?"
            ).use { it.setLong(1, notificationId); it.setString(2, token); it.executeUpdate() }
        } catch (error: FirebaseMessagingException) {
            if (error.messagingErrorCode == MessagingErrorCode.UNREGISTERED) {
                connection.prepareStatement("DELETE FROM dbo.notification_devices WHERE token = ? AND account_id = ?")
                    .use { it.setString(1, token); it.setLong(2, accountId); it.executeUpdate() }
            } else {
                log.warn("Doctor booking FCM delivery failed ({}); retrying", error.messagingErrorCode)
                connection.prepareStatement(
                    """
                    UPDATE dbo.doctor_booking_deliveries
                    SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '5 minutes'
                    WHERE notification_id = ? AND device_token = ?
                    """.trimIndent()
                ).use { it.setLong(1, notificationId); it.setString(2, token); it.executeUpdate() }
            }
        }
        true
    }

    private fun deliverOne(messaging: FirebaseMessaging): Boolean = database.transaction { connection ->
        val delivery = connection.prepareStatement(
            """
            SELECT q.encounter_id, q.account_id, q.device_token
            FROM dbo.notification_deliveries q
            JOIN dbo.notification_devices d ON d.token = q.device_token AND d.account_id = q.account_id
            WHERE q.delivered_at IS NULL AND q.next_attempt_at <= CURRENT_TIMESTAMP
            ORDER BY q.next_attempt_at
            FOR UPDATE OF q SKIP LOCKED LIMIT 1
            """.trimIndent()
        ).use { statement ->
            statement.executeQuery().use { result ->
                if (!result.next()) null else Triple(result.getLong(1), result.getLong(2), result.getString(3))
            }
        } ?: return@transaction false

        val (encounterId, accountId, token) = delivery
        val message = Message.builder()
            .setToken(token)
            .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
            .putData("type", "consultation_result")
            .putData("account_id", accountId.toString())
            .putData("event_id", encounterId.toString())
            .build()
        try {
            messaging.send(message)
            connection.prepareStatement(
                "UPDATE dbo.notification_deliveries SET delivered_at = CURRENT_TIMESTAMP WHERE encounter_id = ? AND device_token = ?"
            ).use { it.setLong(1, encounterId); it.setString(2, token); it.executeUpdate() }
        } catch (error: FirebaseMessagingException) {
            if (error.messagingErrorCode == MessagingErrorCode.UNREGISTERED) {
                connection.prepareStatement("DELETE FROM dbo.notification_devices WHERE token = ? AND account_id = ?")
                    .use { it.setString(1, token); it.setLong(2, accountId); it.executeUpdate() }
            } else {
                log.warn("FCM delivery failed ({}); retrying", error.messagingErrorCode)
                connection.prepareStatement(
                    """
                    UPDATE dbo.notification_deliveries
                    SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '5 minutes'
                    WHERE encounter_id = ? AND device_token = ?
                    """.trimIndent()
                ).use { it.setLong(1, encounterId); it.setString(2, token); it.executeUpdate() }
            }
        }
        true
    }

    override fun close() {
        worker.shutdownNow()
    }
}
