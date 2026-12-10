package com.example.medcare.ui.doctor

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.DoctorDestination
import com.example.medcare.ui.components.MedCareRoleScaffold
import com.example.medcare.ui.theme.MedCareTheme

@Composable
fun DoctorApp(
    account: AuthenticatedAccount = AuthenticatedAccount(-1L, UserRole.DOCTOR),
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onRetryConnection: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var selectedDestination by remember(account.accountId) {
        mutableStateOf(DoctorDestination.RECORDS)
    }
    var selectedPatientId by remember(account.accountId) {
        mutableStateOf<Long?>(null)
    }

    BackHandler(enabled = selectedDestination != DoctorDestination.RECORDS) {
        selectedDestination = DoctorDestination.RECORDS
    }

    MedCareRoleScaffold(
        destinations = DoctorDestination.entries,
        selectedDestination = selectedDestination,
        onSelectDestination = { selectedDestination = it },
        isOnline = isOnline,
        onRetryConnection = onRetryConnection
    ) {
        val navigateToProfile = { selectedDestination = DoctorDestination.PROFILE }
        when (selectedDestination) {
            DoctorDestination.RECORDS -> DoctorPatientRecordsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onOpenPatientExam = { patientId ->
                    selectedPatientId = patientId
                    selectedDestination = DoctorDestination.EXAM
                }
            )
            DoctorDestination.EXAM -> DoctorExamScreen(
                accountId = account.accountId,
                selectedPatientId = selectedPatientId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNavigateToPrescription = { patientId ->
                    selectedPatientId = patientId
                    selectedDestination = DoctorDestination.PRESCRIPTIONS
                }
            )
            DoctorDestination.PRESCRIPTIONS -> DoctorPrescriptionScreen(
                accountId = account.accountId,
                selectedPatientId = selectedPatientId,
                repository = repository,
                onProfileClick = navigateToProfile
            )
            DoctorDestination.REPORTS -> DoctorReportsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile
            )
            DoctorDestination.PROFILE -> DoctorProfileScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onLogout = onLogout
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorAppPreview() {
    MedCareTheme {
        DoctorApp()
    }
}
