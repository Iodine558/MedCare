package com.example.medcare.ui.patient

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.FacilityDirectory
import com.example.medcare.data.HospitalPlace
import com.example.medcare.data.NotificationHelper
import java.time.LocalDate
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.PatientNotificationInbox
import com.example.medcare.data.PatientUpdate
import com.example.medcare.data.PatientUpdateDestination
import com.example.medcare.data.PatientUpdatesReadStore
import com.example.medcare.data.UserRole
import com.example.medcare.data.patientMessageUpdates
import com.example.medcare.data.patientUpdates
import com.example.medcare.ui.components.MedCareTabTransition
import com.example.medcare.ui.components.MedCareRoleScaffold
import com.example.medcare.ui.components.PatientDestination
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun PatientApp(
    account: AuthenticatedAccount = AuthenticatedAccount(-1L, UserRole.PATIENT),
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onRetryConnection: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var selectedDestination by rememberSaveable(account.accountId) {
        mutableStateOf(PatientDestination.HOME)
    }
    var showHelpScreen by remember(account.accountId) {
        mutableStateOf(false)
    }
    var showHospitalMap by remember(account.accountId) { mutableStateOf(false) }
    var mapPlace by remember(account.accountId) { mutableStateOf<HospitalPlace?>(null) }
    var nearbySpecialty by remember(account.accountId) { mutableStateOf<String?>(null) }
    val openMap: (HospitalPlace?) -> Unit = {
        mapPlace = it
        showHospitalMap = true
    }
    var openAiChatSignal by remember(account.accountId) {
        mutableStateOf(0)
    }
    var isAiBubbleVisible by remember(account.accountId) {
        mutableStateOf(true)
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val source = PatientNotificationInbox.source(isDemo = repository?.isRemoteApiEnabled != true)
    val readStore = remember(context, source, account.accountId) {
        PatientUpdatesReadStore(context, source, account.accountId)
    }
    var readFingerprints by remember(readStore) { mutableStateOf(readStore.readFingerprints()) }
    var clearedFingerprints by remember(readStore) { mutableStateOf(readStore.clearedFingerprints()) }
    var updates by remember(readStore) { mutableStateOf<List<PatientUpdate>>(emptyList()) }
    var notificationState by remember(readStore) {
        mutableStateOf<UiState<List<PatientUpdate>>>(UiState.Loading)
    }
    var showNotifications by remember(readStore) { mutableStateOf(false) }
    var notificationReload by remember(readStore) { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle, readStore) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                notificationReload++
                delay(15_000)
            }
        }
    }
    LaunchedEffect(readStore, repository, notificationReload) {
        if (repository == null || account.accountId <= 0L) {
            notificationState = UiState.Success(emptyList())
            return@LaunchedEffect
        }
        try {
            val loaded = withContext(Dispatchers.IO) {
                val patient = repository.getPatientByAccountId(account.accountId)
                    ?: return@withContext null
                BookingCheckInRepository(context, appointmentRepository = repository)
                    .getPatientBookings(patient.id, account.accountId).filter { it.date == LocalDate.now() }
                    .forEach { booking ->
                        val until = booking.absentUntil
                        if (until != null) NotificationHelper.sendAbsenceCountdown(context, booking.appointmentId, booking.roomName, until)
                        else NotificationHelper.cancelAbsenceCountdown(context, booking.appointmentId)
                    }
                patientMessageUpdates(repository.getNotificationsForAccount(account.accountId)) + patientUpdates(
                    repository.getAppointmentDetailsForPatient(patient.id, account.accountId),
                    repository.getLabOrdersWithResultsForPatient(patient.id, account.accountId)
                )
            }
            if (loaded == null) {
                updates = emptyList()
                notificationState = UiState.Empty(
                    title = "Chưa có hồ sơ bệnh nhân",
                    message = "Tài khoản này chưa được liên kết hồ sơ bệnh án."
                )
            } else {
                updates = loaded
                notificationState = UiState.Success(loaded)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("PatientUpdates", "Unable to load patient updates: ${error.javaClass.simpleName}")
            notificationState = UiState.Error(
                title = "Không thể tải thông báo",
                message = if (isOnline) "Có lỗi khi đọc dữ liệu. Vui lòng thử lại." else "Vui lòng kiểm tra kết nối và thử lại.",
                isOffline = !isOnline
            )
        }
    }
    LaunchedEffect(showNotifications, notificationState, readStore) {
        val loaded = (notificationState as? UiState.Success)?.data
        if (showNotifications && loaded != null) {
            readStore.markRead(loaded)
            readFingerprints = loaded.map { it.fingerprint }.toSet()
        }
    }
    val hasUnreadNotifications = updates.any {
        it.fingerprint !in readFingerprints && it.fingerprint !in clearedFingerprints
    }
    val openNotifications: () -> Unit = {
        notificationState = UiState.Loading
        showNotifications = true
        notificationReload++
    }

    BackHandler(
        enabled = showHospitalMap || nearbySpecialty != null || showNotifications || showHelpScreen ||
            selectedDestination != PatientDestination.HOME
    ) {
        if (showHospitalMap) {
            showHospitalMap = false
        } else if (nearbySpecialty != null) {
            nearbySpecialty = null
        } else if (showNotifications) {
            showNotifications = false
        } else if (showHelpScreen) {
            showHelpScreen = false
        } else {
            selectedDestination = PatientDestination.HOME
        }
    }

    if (showHospitalMap) {
        HospitalMapScreen(initialPlace = mapPlace, onBack = { showHospitalMap = false })
        return
    }

    nearbySpecialty?.let { specialty ->
        NearbyFacilitiesScreen(
            initialSpecialty = specialty,
            onBack = { nearbySpecialty = null },
            onBookAtMedCare = {
                nearbySpecialty = null
                selectedDestination = PatientDestination.BOOKING
            }
        )
        return
    }

    if (showHelpScreen) {
        PatientHelpScreen(
            isOnline = isOnline,
            onRetryConnection = onRetryConnection,
            onBack = { showHelpScreen = false }
        )
        return
    }

    if (showNotifications) {
        val visibleState = when (val state = notificationState) {
            is UiState.Success -> UiState.Success(state.data.filter { it.fingerprint !in clearedFingerprints })
            else -> state
        }
        PatientNotificationsScreen(
            state = visibleState,
            onBack = { showNotifications = false },
            onRetry = {
                notificationState = UiState.Loading
                notificationReload++
            },
            onClearAll = {
                readStore.clear(updates)
                clearedFingerprints = updates.map { it.fingerprint }.toSet()
            },
            onNavigate = { destination ->
                showNotifications = false
                selectedDestination = when (destination) {
                    PatientUpdateDestination.APPOINTMENTS -> PatientDestination.APPOINTMENTS
                    PatientUpdateDestination.RESULTS -> PatientDestination.LAB_RESULTS
                    PatientUpdateDestination.PRESCRIPTIONS -> PatientDestination.HOME
                    PatientUpdateDestination.PROFILE -> PatientDestination.PROFILE
                }
            }
        )
        return
    }

    MedCareRoleScaffold(
        destinations = PatientDestination.entries,
        selectedDestination = selectedDestination,
        onSelectDestination = { selectedDestination = it },
        isOnline = isOnline,
        onRetryConnection = onRetryConnection,
        floatingOverlay = {
            AiChatBox(
                repository = repository,
                isOnline = isOnline,
                onRetryConnection = onRetryConnection,
                externalOpenSignal = openAiChatSignal,
                isBubbleVisible = isAiBubbleVisible,
                onDismissBubble = { isAiBubbleVisible = false },
                onFindFacility = { nearbySpecialty = it },
                onBook = { selectedDestination = PatientDestination.BOOKING },
                modifier = Modifier
                    .fillMaxSize()
            )
        }
    ) {
        val navigateToProfile = { selectedDestination = PatientDestination.PROFILE }
        MedCareTabTransition(selectedDestination) { destination -> when (destination) {
            PatientDestination.HOME -> PatientHomeScreen(
                accountId = account.accountId,
                repository = repository,
                isOnline = isOnline,
                onProfileClick = navigateToProfile,
                onNavigateToBooking = { selectedDestination = PatientDestination.BOOKING },
                onNavigateToLabResults = { selectedDestination = PatientDestination.LAB_RESULTS },
                onNotificationClick = openNotifications,
                hasUnreadNotifications = hasUnreadNotifications,
                onOpenHospitalMap = openMap,
                onOpenNearby = { nearbySpecialty = FacilityDirectory.GENERAL },
                onOpenTelehealthChat = {
                    isAiBubbleVisible = true
                    openAiChatSignal++
                }
            )
            PatientDestination.LAB_RESULTS -> LabResultsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotifications,
                hasUnreadNotifications = hasUnreadNotifications
            )
            PatientDestination.BOOKING -> BookingScreen(
                accountId = account.accountId,
                repository = repository,
                isOnline = isOnline,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotifications,
                hasUnreadNotifications = hasUnreadNotifications,
                onBookingCompleted = { selectedDestination = PatientDestination.HOME }
            )
            PatientDestination.APPOINTMENTS -> PatientAppointmentsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotifications,
                hasUnreadNotifications = hasUnreadNotifications
            )
            PatientDestination.PROFILE -> PatientProfileScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNotificationClick = openNotifications,
                hasUnreadNotifications = hasUnreadNotifications,
                onLogout = onLogout,
                onHelpClick = { showHelpScreen = true }
            )
        } }
    }
}

@Preview(showBackground = true)
@Composable
fun PatientAppPreview() {
    MedCareTheme {
        PatientApp()
    }
}
