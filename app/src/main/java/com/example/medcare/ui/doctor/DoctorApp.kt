package com.example.medcare.ui.doctor

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.medcare.data.AppNotification
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.PushNotifications
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.DoctorDestination
import com.example.medcare.ui.components.MedCareRoleScaffold
import com.example.medcare.ui.theme.MedCareTheme
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var notifications by remember(account.accountId) { mutableStateOf<List<AppNotification>>(emptyList()) }
    var notificationError by remember(account.accountId) { mutableStateOf<String?>(null) }
    var notificationLoading by remember(account.accountId) { mutableStateOf(true) }
    var markingNotifications by remember(account.accountId) { mutableStateOf(false) }
    var refreshNotifications by remember(account.accountId) { mutableIntStateOf(0) }
    var notificationsEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    LaunchedEffect(account.accountId, repository) {
        if (repository?.isRemoteApiEnabled == true && FirebaseApp.getApps(context).isNotEmpty() &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsEnabled
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(account.accountId, repository, refreshNotifications, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                try {
                    if (repository != null && account.accountId > 0) {
                        notifications = withContext(Dispatchers.IO) {
                            repository.getDoctorNotifications(account.accountId)
                        }
                    }
                    notificationError = null
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    notificationError = exception.message ?: "Không thể tải thông báo."
                } finally {
                    notificationLoading = false
                }
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
                delay(15_000)
            }
        }
    }
    LaunchedEffect(account.accountId) {
        PushNotifications.doctorBookings.collect { accountId ->
            if (accountId == account.accountId) refreshNotifications++
        }
    }
    val notificationCount = notifications.count { !it.isRead }
    var selectedDestination by remember(account.accountId) {
        mutableStateOf(DoctorDestination.RECORDS)
    }
    var selectedPatientId by remember(account.accountId) {
        mutableStateOf<Long?>(null)
    }
    var examReturnDestination by remember(account.accountId) {
        mutableStateOf(DoctorDestination.RECORDS)
    }
    var recordsRefreshKey by remember(account.accountId) { mutableIntStateOf(0) }

    BackHandler(
        enabled = selectedDestination != DoctorDestination.RECORDS ||
            selectedPatientId != null
    ) {
        if (selectedDestination == DoctorDestination.PRESCRIPTIONS) {
            selectedDestination = DoctorDestination.EXAM
        } else if (selectedDestination == DoctorDestination.EMR) {
            recordsRefreshKey++
            selectedDestination = examReturnDestination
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
    LaunchedEffect(openNotifications, account.accountId) {
        if (openNotifications) {
            showDoctorNotificationDialog = true
            refreshNotifications++
            onNotificationsOpened()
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
            if (it == DoctorDestination.RECORDS) {
                recordsRefreshKey++
            }
        },
        isOnline = isOnline,
        onRetryConnection = onRetryConnection
    ) {
        val navigateToProfile = { selectedDestination = DoctorDestination.PROFILE }
        val openNotificationDialog: () -> Unit = {
            showDoctorNotificationDialog = true
            refreshNotifications = refreshNotifications + 1
        }

        when (selectedDestination) {
            DoctorDestination.RECORDS -> DoctorPatientRecordsScreen(
                accountId = account.accountId,
                repository = repository,
                recordsRefreshKey = recordsRefreshKey,
                notificationCount = notificationCount,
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
                    recordsRefreshKey++
                    selectedPatientId = null
                    selectedDestination = examReturnDestination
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
                notificationCount = notificationCount,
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
                notificationCount = notificationCount,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog
            )
            DoctorDestination.REPORTS -> DoctorReportsScreen(
                accountId = account.accountId,
                repository = repository,
                notificationCount = notificationCount,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog
            )
            DoctorDestination.PROFILE -> DoctorProfileScreen(
                accountId = account.accountId,
                repository = repository,
                notificationCount = notificationCount,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotificationDialog,
                onLogout = onLogout
            )
        }

        if (showDoctorNotificationDialog) {
            DoctorNotificationDialog(
                accountId = account.accountId,
                repository = repository,
                notifications = notifications,
                loadingNotifications = notificationLoading,
                notificationError = notificationError,
                markingNotifications = markingNotifications,
                pushWarning = when {
                    repository?.isRemoteApiEnabled != true -> "Chế độ demo không gửi thông báo giữa các thiết bị."
                    FirebaseApp.getApps(context).isEmpty() -> "Ứng dụng chưa được cấu hình Firebase để nhận thông báo đẩy."
                    !notificationsEnabled -> "Thông báo đang bị tắt. Hãy bật thông báo MedCare trong Cài đặt thiết bị."
                    else -> null
                },
                onMarkRead = { throughId ->
                    if (repository != null && !markingNotifications) {
                        scope.launch {
                            markingNotifications = true
                            try {
                                withContext(Dispatchers.IO) {
                                    repository.markDoctorNotificationsRead(account.accountId, throughId)
                                }
                                refreshNotifications++
                            } catch (exception: CancellationException) {
                                throw exception
                            } catch (exception: Exception) {
                                notificationError = exception.message ?: "Không thể đánh dấu thông báo đã đọc."
                            } finally {
                                markingNotifications = false
                            }
                        }
                    }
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
