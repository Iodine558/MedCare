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
    var examReturnDestination by remember(account.accountId) {
        mutableStateOf(DoctorDestination.RECORDS)
    }

    BackHandler(
        enabled = selectedDestination != DoctorDestination.RECORDS ||
            selectedPatientId != null
    ) {
        if (selectedDestination == DoctorDestination.PRESCRIPTIONS) {
            selectedDestination = DoctorDestination.EXAM
        } else if (selectedDestination == DoctorDestination.EXAM && selectedPatientId != null) {
            selectedPatientId = null
            if (examReturnDestination != DoctorDestination.EXAM) {
                selectedDestination = examReturnDestination
            }
        } else {
            selectedPatientId = null
            selectedDestination = DoctorDestination.RECORDS
        }
    }

    val selectedNavigationDestination = if (selectedDestination == DoctorDestination.PRESCRIPTIONS) {
        DoctorDestination.EXAM
    } else {
        selectedDestination
    }

    var showDoctorNotificationDialog by remember(account.accountId) {
        mutableStateOf(false)
    }

    MedCareRoleScaffold(
        destinations = DoctorDestination.entries.filterNot {
            it == DoctorDestination.PRESCRIPTIONS
        },
        selectedDestination = selectedNavigationDestination,
        onSelectDestination = {
            selectedDestination = it
            selectedPatientId = null
        },
        isOnline = isOnline,
        onRetryConnection = onRetryConnection
    ) {
        val navigateToProfile = { selectedDestination = DoctorDestination.PROFILE }
        val openNotificationDialog = { showDoctorNotificationDialog = true }

        when (selectedDestination) {
            DoctorDestination.RECORDS -> DoctorPatientRecordsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog,
                onOpenPatientExam = { patientId ->
                    examReturnDestination = DoctorDestination.RECORDS
                    selectedPatientId = patientId
                    selectedDestination = DoctorDestination.EXAM
                }
            )
            DoctorDestination.EXAM -> DoctorExamScreen(
                accountId = account.accountId,
                selectedPatientId = selectedPatientId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog,
                onOpenPatientExam = { patientId ->
                    examReturnDestination = DoctorDestination.EXAM
                    selectedPatientId = patientId
                },
                onBackToQueue = { selectedPatientId = null },
                onNavigateToPrescription = { patientId ->
                    selectedPatientId = patientId
                    selectedDestination = DoctorDestination.PRESCRIPTIONS
                }
            )
            DoctorDestination.PRESCRIPTIONS -> DoctorPrescriptionScreen(
                accountId = account.accountId,
                selectedPatientId = selectedPatientId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog
            )
            DoctorDestination.REPORTS -> DoctorReportsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog
            )
            DoctorDestination.PROFILE -> DoctorProfileScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog,
                onLogout = onLogout
            )
        }

        if (showDoctorNotificationDialog) {
            DoctorNotificationDialog(
                accountId = account.accountId,
                repository = repository,
                onDismiss = { showDoctorNotificationDialog = false }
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
