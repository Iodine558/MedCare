package com.example.medcare.data

data class Patient(
    val id: Long,
    val accountId: Long?,
    val medicalRecordCode: String,
    val fullName: String,
    val identityCard: String? = null,
    val dateOfBirth: String?,
    val gender: String?,
    val phone: String?,
    val address: String?
)

data class DuplicatePatientGroup(
    val reason: String,
    val patients: List<Patient>
)

sealed interface PatientOperationResult {
    data class Success(val patient: Patient) : PatientOperationResult
    data class Error(val message: String) : PatientOperationResult
}

sealed interface MergePatientResult {
    data class Success(val primaryPatientId: Long, val duplicatePatientId: Long) : MergePatientResult
    data class Error(val message: String) : MergePatientResult
}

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
