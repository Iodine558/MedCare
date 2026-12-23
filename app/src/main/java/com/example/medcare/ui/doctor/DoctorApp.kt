package com.example.medcare.ui.doctor

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.example.medcare.data.AppNotification
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.ui.components.AutoRefreshEffect
import com.example.medcare.ui.components.MedCareTabTransition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    var notifications by remember(account.accountId) { mutableStateOf<List<AppNotification>>(emptyList()) }
    var notificationReload by remember(account.accountId) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(account.accountId, repository, notificationReload) {
        if (repository == null || account.accountId <= 0L) return@LaunchedEffect
        notifications = withContext(Dispatchers.IO) { repository.getNotificationsForAccount(account.accountId) }
    }
    AutoRefreshEffect(key = account.accountId, enabled = repository != null) { notificationReload++ }
    val hasUnread = notifications.any { !it.isRead }
    val markAllRead: () -> Unit = {
        scope.launch {
            withContext(Dispatchers.IO) { repository?.markNotificationsAsRead(account.accountId) }
            notificationReload++
        }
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

        MedCareTabTransition(selectedDestination) { destination -> when (destination) {
            DoctorDestination.RECORDS -> DoctorPatientRecordsScreen(
                accountId = account.accountId,
                repository = repository,
                hasUnreadNotifications = hasUnread,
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
                hasUnreadNotifications = hasUnread,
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
                onNotificationClick = openNotificationDialog,
                hasUnreadNotifications = hasUnread,
                onBack = { selectedDestination = DoctorDestination.EXAM }
            )
            DoctorDestination.REPORTS -> DoctorReportsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog,
                hasUnreadNotifications = hasUnread
            )
            DoctorDestination.PROFILE -> DoctorProfileScreen(
                accountId = account.accountId,
                repository = repository,
                hasUnreadNotifications = hasUnread,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog,
                onLogout = onLogout
            )
        } }

        if (showDoctorNotificationDialog) {
            DoctorNotificationDialog(
                notifications = notifications,
                onMarkAllRead = markAllRead,
                onOpen = {
                    markAllRead()
                    showDoctorNotificationDialog = false
                    selectedPatientId = null
                    selectedDestination = DoctorDestination.EXAM
                },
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
