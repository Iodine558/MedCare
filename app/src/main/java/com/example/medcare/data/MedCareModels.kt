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

data class Medicine(
    val id: Long,
    val code: String,
    val name: String,
    val category: String,
    val activeIngredient: String?,
    val unit: String?,
    val dosageForm: String?,
    val defaultUsage: String?
)

data class MedicalService(
    val id: Long,
    val code: String,
    val name: String,
    val category: String,
    val unitPriceMinor: Int,
    val description: String?
)

enum class AllergyStatus(val code: String, val label: String) {
    CHUA_RO_TIEN_SU("CHUA_RO_TIEN_SU", "Chưa rõ tiền sử dị ứng"),
    KHONG_CO_DI_UNG("KHONG_CO_DI_UNG", "Không có dị ứng"),
    DA_XAC_NHAN_DI_UNG("DA_XAC_NHAN_DI_UNG", "Đã xác nhận dị ứng")
}

data class PatientAllergy(
    val id: Long,
    val patientId: Long,
    val substance: String,
    val reaction: String?,
    val severity: String,
    val source: String? = null,
    val confirmedByDoctorName: String? = null,
    val status: AllergyStatus = AllergyStatus.DA_XAC_NHAN_DI_UNG
)

data class AllergyWarningResult(
    val hasWarning: Boolean,
    val warningMessage: String? = null,
    val allergyDetails: PatientAllergy? = null
)

sealed interface AllergyOperationResult {
    data class Success(val allergy: PatientAllergy) : AllergyOperationResult
    data class Error(val message: String) : AllergyOperationResult
}
