package com.example.medcare.ui.doctor

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.app.NotificationManagerCompat
import com.example.medcare.data.AppNotification
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.ui.components.AutoRefreshEffect
import com.example.medcare.ui.components.MedCareTabTransition
import com.example.medcare.data.PushNotifications
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CancellationException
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
    openNotifications: Boolean = false,
    onNotificationsOpened: () -> Unit = {},
    onRetryConnection: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var selectedDestination by rememberSaveable(account.accountId) {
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
            // Quay lại bệnh án thì vẫn giữ bệnh nhân đang xem.
            if (examReturnDestination != DoctorDestination.EMR) selectedPatientId = null
            if (examReturnDestination != DoctorDestination.EXAM) {
                selectedDestination = examReturnDestination
            }
        } else {
            selectedPatientId = null
            selectedDestination = DoctorDestination.RECORDS
        }
    }

    val selectedNavigationDestination = when (selectedDestination) {
        DoctorDestination.PRESCRIPTIONS -> DoctorDestination.EXAM
        DoctorDestination.EMR -> DoctorDestination.RECORDS
        else -> selectedDestination
    }

    var showDoctorNotificationDialog by remember(account.accountId) {
        mutableStateOf(false)
    }
    var notifications by remember(account.accountId) { mutableStateOf<List<AppNotification>>(emptyList()) }
    var notificationReload by remember(account.accountId) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    var notificationError by remember(account.accountId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val isRemote = repository?.isRemoteApiEnabled == true
    val hasFirebase = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    LaunchedEffect(account.accountId, isRemote) {
        if (isRemote && hasFirebase && !notificationsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(account.accountId, repository, notificationReload) {
        if (repository == null || account.accountId <= 0L) return@LaunchedEffect
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        try {
            notifications = withContext(Dispatchers.IO) { repository.getDoctorNotifications(account.accountId) }
            notificationError = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            notificationError = error.message ?: "Không thể tải thông báo."
        }
    }
    AutoRefreshEffect(
        key = account.accountId,
        intervalMillis = if (isRemote) 15_000 else 5_000,
        enabled = repository != null
    ) { notificationReload++ }
    LaunchedEffect(account.accountId) {
        PushNotifications.doctorBookings.collect { if (it == account.accountId) notificationReload++ }
    }
    LaunchedEffect(openNotifications, account.accountId) {
        if (openNotifications) {
            showDoctorNotificationDialog = true
            notificationReload++
            onNotificationsOpened()
        }
    }
    val hasUnread = notifications.any { !it.isRead }
    val markAllRead: () -> Unit = {
        val throughId = notifications.maxOfOrNull { it.id } ?: 0L
        if (hasUnread && throughId > 0L) scope.launch {
            try {
                withContext(Dispatchers.IO) { repository?.markDoctorNotificationsRead(account.accountId, throughId) }
                notificationReload++
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                notificationError = error.message ?: "Không thể đánh dấu thông báo đã đọc."
            }
        }
    }
    MedCareRoleScaffold(
        destinations = DoctorDestination.entries.filterNot {
            it == DoctorDestination.PRESCRIPTIONS || it == DoctorDestination.EMR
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
                    selectedDestination = DoctorDestination.EMR
                }
            )
            DoctorDestination.EMR -> DoctorEmrScreen(
                accountId = account.accountId,
                selectedPatientId = selectedPatientId,
                repository = repository,
                onBack = {
                    selectedPatientId = null
                    selectedDestination = DoctorDestination.RECORDS
                },
                onOpenExam = { patientId ->
                    examReturnDestination = DoctorDestination.EMR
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
                errorMessage = notificationError,
                hint = when {
                    !isRemote -> null
                    !hasFirebase -> "Ứng dụng chưa cấu hình Firebase nên không nhận được thông báo khi đang đóng."
                    !notificationsEnabled -> "Thông báo đang tắt. Bật thông báo MedCare trong Cài đặt của máy."
                    else -> null
                },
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
