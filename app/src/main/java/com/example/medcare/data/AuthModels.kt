package com.example.medcare.data

enum class UserRole(val code: String, val label: String) {
    PATIENT("PATIENT", "Bệnh nhân"),
    DOCTOR("DOCTOR", "Bác sĩ"),
    ADMIN("ADMIN", "Quản trị")
}

enum class Permission {
    VIEW_OWN_PATIENT_DATA,
    VIEW_PATIENT_RECORDS,
    MANAGE_APPOINTMENTS,
    MANAGE_PRESCRIPTIONS,
    MANAGE_CHARGES,
    MANAGE_ACCOUNTS,
    VIEW_AUDIT_LOG
}

data class AuthenticatedAccount(
    val accountId: Long,
    val role: UserRole
)

data class RememberedLogin(
    val identifier: String,
    val password: String,
    val role: UserRole
)

sealed interface LoginResult {
    data class Success(val account: AuthenticatedAccount) : LoginResult
    data class OtpRequired(val account: AuthenticatedAccount) : LoginResult
    data class Failure(val message: String) : LoginResult
    data class Locked(val lockedUntilMillis: Long) : LoginResult
}

sealed interface PatientRegistrationResult {
    data class Success(val identifier: String) : PatientRegistrationResult
    data class Failure(val message: String) : PatientRegistrationResult
}
