package com.example.medcare.data

import android.content.Context
import java.security.MessageDigest

data class PatientUpdate(
    val title: String,
    val detail: String,
    val fingerprint: String,
    val destination: PatientUpdateDestination
)

enum class PatientUpdateDestination { APPOINTMENTS, RESULTS, PRESCRIPTIONS, PROFILE }

/** Lịch khám và kết quả đã có mục riêng ở [patientUpdates]; phần này thêm đơn thuốc, chẩn đoán và dị ứng. */
fun patientMessageUpdates(notifications: List<AppNotification>): List<PatientUpdate> =
    notifications.mapNotNull { item ->
        val destination = when (item.type) {
            NotificationType.REMINDER, NotificationType.QUEUE, NotificationType.REVIEW ->
                PatientUpdateDestination.APPOINTMENTS
            NotificationType.CHARGE -> PatientUpdateDestination.PROFILE
            NotificationType.PRESCRIPTION -> PatientUpdateDestination.PRESCRIPTIONS
            NotificationType.ENCOUNTER -> PatientUpdateDestination.PROFILE
            NotificationType.ALLERGY -> PatientUpdateDestination.PROFILE
            else -> return@mapNotNull null
        }
        PatientUpdate(
            title = item.title,
            detail = "${item.message}\n${ClinicSchedule.formatDateTime(item.createdAt)}",
            fingerprint = updateFingerprint("message", item.id, item.title, item.message),
            destination = destination
        )
    }

fun patientUpdates(
    appointments: List<AppointmentDetails>,
    orders: List<LabOrderWithResult>
): List<PatientUpdate> {
    val appointmentUpdates = appointments.map { details ->
        val appointment = details.appointment
        val status = AppointmentStatus.label(appointment.status)
        PatientUpdate(
            title = "Lịch khám ${appointment.code}: $status",
            detail = "${ClinicSchedule.formatDateTime(appointment.time)} · ${details.doctorName}",
            fingerprint = updateFingerprint(
                "appointment", appointment.id, appointment.status, appointment.time,
                details.doctorName, details.doctorSpecialty
            ),
            destination = PatientUpdateDestination.APPOINTMENTS
        )
    }
    val resultUpdates = orders.mapNotNull { order ->
        val result = order.result
        if (result == null || order.orderStatus == "DA_HUY") return@mapNotNull null
        PatientUpdate(
            title = "Có kết quả: ${order.description}",
            detail = listOfNotNull(order.orderCode, result.time?.let(ClinicSchedule::formatDateTime)).joinToString(" · "),
            fingerprint = updateFingerprint(
                "result", order.orderId, result.id, result.status, result.time,
                result.value, result.unit, result.referenceRange, order.description
            ),
            destination = PatientUpdateDestination.RESULTS
        )
    }
    return appointmentUpdates + resultUpdates
}

private fun updateFingerprint(vararg fields: Any?): String {
    val data = fields.joinToString("") { field ->
        if (field == null) "-1:" else field.toString().let { "${it.length}:$it" }
    }
    return MessageDigest.getInstance("SHA-256")
        .digest(data.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

class PatientUpdatesReadStore(context: Context, source: String, accountId: Long) {
    private val preferences = context.getSharedPreferences("patient_updates_read", Context.MODE_PRIVATE)
    private val key = updateFingerprint(source, accountId)

    fun readFingerprints(): Set<String> = preferences.getStringSet(key, emptySet())?.toSet().orEmpty()

    fun clearedFingerprints(): Set<String> =
        preferences.getStringSet("${key}_cleared", emptySet())?.toSet().orEmpty()

    fun markRead(updates: List<PatientUpdate>) {
        preferences.edit().putStringSet(key, updates.map { it.fingerprint }.toSet()).apply()
    }

    fun clear(updates: List<PatientUpdate>) {
        preferences.edit().putStringSet(
            "${key}_cleared", updates.map { it.fingerprint }.toSet()
        ).apply()
    }
}
