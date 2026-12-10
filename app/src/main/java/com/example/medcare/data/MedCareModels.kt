package com.example.medcare.data

data class Patient(
    val id: Long,
    val accountId: Long?,
    val medicalRecordCode: String,
    val fullName: String,
    val dateOfBirth: String?,
    val gender: String?,
    val phone: String?,
    val address: String?
)

data class Doctor(
    val id: Long,
    val accountId: Long,
    val licenseCode: String,
    val fullName: String,
    val specialty: String?
)

data class Allergy(
    val id: Long,
    val patientId: Long,
    val substance: String,
    val reaction: String?,
    val severity: String
)

data class Appointment(
    val id: Long,
    val code: String,
    val patientId: Long,
    val doctorId: Long,
    val time: String,
    val status: String,
    val reason: String?
)

data class AppointmentDetails(
    val appointment: Appointment,
    val patientName: String,
    val doctorName: String,
    val doctorSpecialty: String?
)

data class Encounter(
    val id: Long,
    val code: String,
    val appointmentId: Long?,
    val patientId: Long,
    val doctorId: Long,
    val time: String,
    val diagnosis: String?,
    val notes: String?
)

data class Prescription(
    val id: Long,
    val code: String,
    val encounterId: Long,
    val patientId: Long,
    val doctorId: Long,
    val medicine: String,
    val dosage: String?,
    val instructions: String?,
    val doctorName: String? = null
)

data class LabResult(
    val id: Long,
    val code: String,
    val orderId: Long,
    val patientId: Long,
    val value: String?,
    val unit: String?,
    val referenceRange: String?,
    val status: String,
    val time: String?
)

data class LabOrderWithResult(
    val orderId: Long,
    val orderCode: String,
    val orderType: String,
    val description: String,
    val orderStatus: String,
    val doctorName: String,
    val result: LabResult?
)

data class Charge(
    val id: Long,
    val code: String,
    val encounterId: Long?,
    val patientId: Long,
    val description: String,
    val amountMinor: Int,
    val status: String
)

data class PatientRecordOverview(
    val patient: Patient,
    val allergies: List<Allergy>,
    val latestAppointment: Appointment?,
    val latestEncounter: Encounter?
)

data class AccountSummary(
    val accountId: Long,
    val username: String,
    val identifier: String,
    val roleCode: String,
    val roleName: String,
    val displayName: String,
    val active: Boolean
)

data class AuditLogEntry(
    val id: Long,
    val accountId: Long?,
    val actorName: String?,
    val action: String,
    val entityType: String,
    val entityId: String?,
    val details: String?,
    val createdAt: String
)
