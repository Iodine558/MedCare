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

data class Appointment(
    val id: Long,
    val code: String,
    val patientId: Long,
    val doctorId: Long,
    val time: String,
    val status: String,
    val reason: String?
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

data class VitalSigns(
    val id: Long,
    val encounterId: Long,
    val measuredAt: String,
    val systolicMmHg: Int?,
    val diastolicMmHg: Int?,
    val heartRateBpm: Int?,
    val temperatureCelsius: Double?,
    val respiratoryRateBpm: Int?,
    val oxygenSaturationPercent: Double?,
    val weightKg: Double?
)
