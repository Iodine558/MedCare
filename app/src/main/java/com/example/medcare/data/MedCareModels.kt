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

data class PatientAccountOption(
    val accountId: Long,
    val username: String,
    val displayName: String,
    val patient: Patient?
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
    val reason: String?,
    val queueNumber: Int? = null,
    val roomName: String? = null,
    val checkedInAt: String? = null
)

data class AppointmentDetails(
    val appointment: Appointment,
    val patientName: String,
    val doctorName: String,
    val doctorSpecialty: String?
)

data class Facility(
    val id: Long,
    val code: String,
    val name: String,
    val address: String,
    val phone: String,
    val active: Boolean = true
)

data class Department(
    val id: Long,
    val facilityId: Long,
    val code: String,
    val name: String,
    val description: String? = null
)

data class DoctorSchedule(
    val id: Long,
    val doctorId: Long,
    val facilityId: Long,
    val departmentId: Long,
    val workDate: String,
    val shiftType: String,
    val maxPatients: Int = 20,
    val status: String = "HOAT_DONG"
)

data class Vitals(
    val bpSystolic: Int? = null,
    val bpDiastolic: Int? = null,
    val pulse: Int? = null,
    val temperature: Double? = null,
    val bloodGlucose: Double? = null,
    val weight: Double? = null,
    val height: Double? = null,
    val spo2: Int? = null
)

enum class EncounterType(val code: String, val label: String) {
    INPATIENT("INPATIENT", "Nội trú"),
    OUTPATIENT("OUTPATIENT", "Ngoại trú"),
    EMERGENCY("EMERGENCY", "Cấp cứu");

    companion object {
        fun fromCode(code: String?): EncounterType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: OUTPATIENT
    }
}

data class Encounter(
    val id: Long,
    val code: String,
    val appointmentId: Long?,
    val patientId: Long,
    val doctorId: Long,
    val time: String,
    val diagnosis: String?,
    val notes: String?,
    val status: String = "DRAFT",
    val symptoms: String? = null,
    val vitalSigns: String? = null,
    val completedAt: String? = null,
    val updatedAt: String? = null,
    val vitals: Vitals? = null,
    val encounterType: EncounterType = EncounterType.OUTPATIENT
)

data class RelativeProfile(
    val id: Long,
    val patientId: Long,
    val fullName: String,
    val relationship: String,
    val phone: String?,
    val dateOfBirth: String?,
    val gender: String?,
    val identityCard: String? = null,
    val linkedPatientId: Long? = null,
    val linkedPatientMedicalRecordCode: String? = null
)

data class HealthInsurance(
    val cardNumber: String,
    val validFrom: String?,
    val validUntil: String?,
    val registeredFacility: String?
)

data class HealthArticle(
    val id: Long,
    val title: String,
    val category: String,
    val summary: String,
    val content: String,
    val author: String,
    val publishedDate: String
)

data class PrescriptionItem(
    val medicineId: Long,
    val medicineName: String,
    val dosageForm: String?,
    val strength: String?,
    val quantity: Int,
    val dosePerIntake: String,
    val timesPerDay: Int,
    val days: Int,
    val usageTime: String,
    val notes: String? = null
)

data class PrescriptionDetails(
    val prescription: Prescription,
    val patient: Patient,
    val doctor: Doctor,
    val diagnosis: String,
    val ageInMonths: Int? = null,
    val childWeight: Double? = null,
    val accompanyingPerson: String? = null,
    val items: List<PrescriptionItem>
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

sealed interface LabResultOperationResult {
    data class Success(val result: LabResult) : LabResultOperationResult
    data class Error(val message: String) : LabResultOperationResult
}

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

data class AccountProvisionRequest(
    val username: String,
    val identifier: String,
    val password: String,
    val role: UserRole,
    val displayName: String,
    val profileCode: String? = null,
    val specialty: String? = null
)

sealed interface AccountProvisionResult {
    data class Success(val account: AccountSummary) : AccountProvisionResult
    data class Error(val message: String) : AccountProvisionResult
}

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

data class AccountSession(
    val sessionId: String,
    val accountId: Long,
    val deviceName: String?,
    val ipAddress: String?,
    val createdAt: String?,
    val expiresAt: String?,
    val active: Boolean
)

data class BackupStatus(
    val verified: Boolean,
    val environment: String?,
    val lastBackupAt: String?,
    val result: String?
)

data class BackupRestoreResult(
    val success: Boolean,
    val environment: String?,
    val message: String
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
) {
    /** Bệnh nhân tự khai và bác sĩ chưa xác nhận; khác với dòng giữ chỗ "chưa rõ tiền sử". */
    val isPendingDeclaration: Boolean
        get() = id > 0L && status == AllergyStatus.CHUA_RO_TIEN_SU && source == PATIENT_DECLARED

    companion object {
        const val PATIENT_DECLARED = "Bệnh nhân khai báo"
    }
}

data class AllergyWarningResult(
    val hasWarning: Boolean,
    val warningMessage: String? = null,
    val allergyDetails: PatientAllergy? = null
)

sealed interface AllergyOperationResult {
    data class Success(val allergy: PatientAllergy) : AllergyOperationResult
    data class Error(val message: String) : AllergyOperationResult
}

data class AppNotification(
    val id: Long,
    val recipientAccountId: Long,
    val senderAccountId: Long?,
    val title: String,
    val message: String,
    val type: String, // "NEW_APPOINTMENT", "DOCTOR_ADVICE", "SYSTEM_ALERT"
    val isRead: Boolean = false,
    val createdAt: String
)

/** Loại thông báo quyết định màn hình được mở khi người nhận bấm vào. */
object NotificationType {
    const val APPOINTMENT = "APPOINTMENT"
    const val ENCOUNTER = "ENCOUNTER"
    const val PRESCRIPTION = "PRESCRIPTION"
    const val LAB_RESULT = "LAB_RESULT"
    const val ALLERGY = "ALLERGY"
    const val REMINDER = "REMINDER"
}

data class DoctorReportMetrics(
    val filterType: Int, // 0: Hom nay, 1: Thang nay, 2: Quy nay
    val examinedPatientsCount: Int,
    val bookedAppointmentsCount: Int,
    val prescriptionsIssuedCount: Int,
    val labOrdersRequestedCount: Int,
    val totalRevenueMinor: Int,
    val calculationFormulaText: String
)
