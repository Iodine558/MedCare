package com.example.medcare.ui.patient

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.Build
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarMonth

import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.PeopleAlt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.style.TextOverflow
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.VitalAssessment
import com.example.medcare.data.VitalLevel
import com.example.medcare.data.VitalSigns
import com.example.medcare.ui.components.ActionNotice
import com.example.medcare.ui.components.AutoRefreshEffect
import com.example.medcare.ui.components.MedCareNotice
import com.example.medcare.ui.components.pressScale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.MedicationReminder
import com.example.medcare.data.MedicationReminderManager
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientBookingItem
import com.example.medcare.data.Prescription
import com.example.medcare.data.Vitals
import com.example.medcare.data.formatMedicationReminderTime
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import com.example.medcare.ui.components.createQrBitmap
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NearMe
import com.example.medcare.data.HospitalMap
import com.example.medcare.data.HospitalPlace
import com.example.medcare.data.MedicationPhase
import com.example.medcare.data.QueueTimeline

data class PatientHomeData(
    val patient: Patient,
    val prescriptions: List<Prescription>,
    val bookings: List<PatientBookingItem> = emptyList(),
    val medicationReminders: List<MedicationReminder> = emptyList(),
    val latestVitals: Vitals? = null,
    val vitalsRecordedAt: String? = null,
    val queue: QueueTimeline? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PatientHomeScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onProfileClick: () -> Unit = {},
    onNavigateToBooking: () -> Unit = {},
    onNavigateToLabResults: () -> Unit = {},
    onOpenTelehealthChat: () -> Unit = {},
    onOpenHospitalMap: (HospitalPlace?) -> Unit = {},
    onOpenNearby: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    hasUnreadNotifications: Boolean = false
) {
    var uiState by remember(accountId) { mutableStateOf<UiState<PatientHomeData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showPrescriptionsDialog by remember(accountId) { mutableStateOf(false) }
    var showCardQrDialog by remember(accountId) { mutableStateOf(false) }
    var selectedBookingForQr by remember(accountId) { mutableStateOf<PatientBookingItem?>(null) }
    var bookingNotice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    var qrError by remember(accountId) { mutableStateOf<String?>(null) }
    var isCheckingIn by remember(accountId) { mutableStateOf(false) }

    var reminderTimesByPrescription by remember(accountId) {
        mutableStateOf<Map<Long, List<Int>>>(emptyMap())
    }
    var pendingReminderPrescription by remember(accountId) {
        mutableStateOf<Prescription?>(null)
    }
    var reminderMessage by remember(accountId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun showReminderTimePicker(prescription: Prescription) {
        val now = Calendar.getInstance()
        TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                val minuteOfDay = hourOfDay * 60 + minute
                scope.launch {
                    try {
                        val added = withContext(Dispatchers.IO) {
                            MedicationReminderManager.add(
                                context = context,
                                accountId = accountId,
                                prescriptionId = prescription.id,
                                medicine = prescription.medicine,
                                minuteOfDay = minuteOfDay
                            )
                        }
                        if (added) {
                            val times = reminderTimesByPrescription[prescription.id].orEmpty()
                            reminderTimesByPrescription =
                                reminderTimesByPrescription +
                                    (prescription.id to (times + minuteOfDay).distinct().sorted())
                        } else {
                            reminderMessage = "Giờ nhắc này đã được đặt cho thuốc này."
                        }
                    } catch (error: SQLiteException) {
                        reminderMessage =
                            "Không thể lưu giờ nhắc. Vui lòng thử lại. ${error.message.orEmpty()}"
                    }
                }
            },
            now.get(Calendar.HOUR_OF_DAY),
            now.get(Calendar.MINUTE),
            true
        ).show()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val prescription = pendingReminderPrescription
        pendingReminderPrescription = null
        if (granted && prescription != null) {
            if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                showReminderTimePicker(prescription)
            } else {
                reminderMessage =
                    "Thông báo đang bị tắt cho MedCare. Hãy bật quyền thông báo trong Cài đặt rồi thử lại."
            }
        } else {
            reminderMessage =
                "Cần cho phép thông báo để MedCare có thể nhắc bạn uống thuốc."
        }
    }

    fun requestReminderTime(prescription: Prescription) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingReminderPrescription = prescription
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            reminderMessage =
                "Thông báo đang bị tắt cho MedCare. Hãy bật quyền thông báo trong Cài đặt rồi thử lại."
        } else {
            showReminderTimePicker(prescription)
        }
    }

    AutoRefreshEffect(key = accountId, enabled = repository != null && accountId > 0L) { reloadKey++ }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewPatientHomeData())
            return@LaunchedEffect
        }
        if (uiState !is UiState.Success) {
            uiState = UiState.Loading
        }
        val loaded: UiState<PatientHomeData> = withContext(Dispatchers.IO) {
            runCatching {
                val patient = try {
                    repository.getPatientByAccountId(accountId)
                } catch (error: Exception) {
                    Log.e("PatientHome", "Unable to load patient account=$accountId", error)
                    throw error
                }
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ bệnh nhân",
                        message = "Tài khoản này chưa được liên kết hồ sơ bệnh án.",
                        actionLabel = "Tải lại"
                    )
                } else {
                    val prescriptions = runCatching {
                        repository.getPrescriptionsForPatient(patient.id, accountId)
                    }.onFailure {
                        Log.e("PatientHome", "Unable to load prescriptions patient=${patient.id}", it)
                    }.getOrDefault(emptyList())
                    val latestVitalsEncounter = runCatching {
                        repository.getEncountersForPatient(patient.id, accountId)
                            .firstOrNull { it.vitals != null }
                    }.onFailure {
                        Log.e("PatientHome", "Unable to load encounters patient=${patient.id}", it)
                    }.getOrNull()
                    // Hết đợt uống thì ngừng nhắc, vì đơn đó không còn hiện để người dùng tự tắt.
                    val finished = prescriptions.filter { it.phase() == MedicationPhase.FINISHED }.map { it.id }.toSet()
                    val medicationReminders = runCatching {
                        MedicationReminderManager.getForAccount(context, accountId)
                            .filter { it.prescriptionId in finished }
                            .also { remindersToRemove ->
                                remindersToRemove.forEach { MedicationReminderManager.remove(context, it) }
                            }
                        MedicationReminderManager.getForAccount(context, accountId)
                    }.onFailure {
                        Log.e("PatientHome", "Unable to load medication reminders account=$accountId", it)
                    }.getOrDefault(emptyList())
                    val bookingRepository = BookingCheckInRepository(context, appointmentRepository = repository)
                    val bookings = runCatching {
                        bookingRepository.getPatientBookings(patient.id, accountId)
                    }.onFailure {
                        Log.e("PatientHome", "Unable to load bookings patient=${patient.id}", it)
                    }.getOrDefault(emptyList())
                    val queue = bookings.firstOrNull { it.isUpcoming && it.status in AppointmentStatus.inClinic }
                        ?.let {
                            runCatching {
                                bookingRepository.getQueueTimeline(accountId, it.appointmentId)
                            }.getOrNull()
                        }
                    UiState.Success(
                        PatientHomeData(
                            patient = patient,

                            prescriptions = prescriptions,
                            bookings = bookings,
                            medicationReminders = medicationReminders,
                            latestVitals = latestVitalsEncounter?.vitals,
                            vitalsRecordedAt = latestVitalsEncounter?.time,
                            queue = queue
                        )
                    )
                }
            }.getOrElse {
                val errorDetail = it.javaClass.simpleName
                Log.e("PatientHome", "Unable to build patient home account=$accountId: $errorDetail", it)
                UiState.Error(
                    title = "Không thể tải trang chủ",
                    message = "Đã xảy ra lỗi khi đọc dữ liệu hồ sơ bệnh nhân ($errorDetail).",
                    isOffline = !isOnline
                )
            }
        }
        // Một lần làm mới lỗi không được xóa dữ liệu đang hiển thị.
        if (loaded !is UiState.Error || uiState !is UiState.Success) uiState = loaded
    }

    LaunchedEffect(accountId, uiState) {
        val homeData = (uiState as? UiState.Success)?.data ?: return@LaunchedEffect
        reminderTimesByPrescription = homeData.medicationReminders
            .groupBy { it.prescriptionId }
            .mapValues { (_, reminders) -> reminders.map { it.minuteOfDay } }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = 84.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "BỆNH NHÂN",
            onNotificationClick = onNotificationClick,
            showNotificationDot = hasUnreadNotifications,
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải thông tin bệnh nhân...",
                onRetry = { reloadKey++ }
            ) { homeData ->
                val patient = homeData.patient
                val activeBooking = homeData.bookings.filter { it.isUpcoming }.minWithOrNull(
                    compareBy<PatientBookingItem> { it.status !in AppointmentStatus.inClinic }
                        .thenBy { it.dateIso }
                        .thenBy { it.timeRange }
                )
                // Patient Welcome Card
                MedCareCard(onClick = onProfileClick) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(modifier = Modifier.size(56.dp)) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = null,
                                            modifier = Modifier.size(30.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.medCareColors.success)
                                        .align(Alignment.BottomEnd)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Xin chào,",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = patient.fullName,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Mã HS: ${patient.medicalRecordCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        MedCareTonalButton(
                            text = "Thẻ KCB",
                            icon = Icons.Default.QrCode,
                            onClick = { showCardQrDialog = true }
                        )
                    }
                }

                // Upcoming Appointment Banner
                if (activeBooking != null) {
                    MedCareCard(containerColor = MaterialTheme.colorScheme.primary) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Event,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = when {
                                            activeBooking.status == AppointmentStatus.IN_PROGRESS -> "Đang khám tại phòng khám"
                                            activeBooking.status in AppointmentStatus.inClinic -> "Đã check-in, chờ gọi khám"
                                            activeBooking.canCheckIn -> "Lịch khám hôm nay"
                                            else -> "Lịch khám sắp tới"
                                        },
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                    shape = MaterialTheme.shapes.extraLarge
                                ) {
                                    Text(
                                        text = activeBooking.appointmentCode,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CalendarMonth,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "Thời gian khám",
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Text(
                                            text = "${activeBooking.timeRange}, ${activeBooking.dateLabel}",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = activeBooking.reason,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Bác sĩ: ${activeBooking.doctorName}",
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Chuyên khoa: ${activeBooking.specialty}",
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MedCareTonalButton(
                                    text = "Đặt lịch mới",
                                    icon = Icons.Default.Event,
                                    containerColor = MaterialTheme.colorScheme.onPrimary,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    onClick = onNavigateToBooking,
                                    modifier = Modifier.weight(1f)
                                )
                                MedCareTonalButton(
                                    text = "Xem kết quả",
                                    containerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f),
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    onClick = onNavigateToLabResults
                                )
                            }
                        }
                    }
                } else {
                    MedCareEmptyState(
                        title = "Chưa có lịch hẹn sắp tới",
                        message = "Bạn có thể chủ động đặt lịch khám trực tuyến với bác sĩ chuyên khoa.",
                        icon = Icons.Default.Event,
                        actionLabel = "Đặt lịch ngay",
                        onAction = onNavigateToBooking
                    )
                }

                if (activeBooking != null) {
                    MedCareCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Check-in và hàng đợi",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Tự cập nhật khi bác sĩ gọi khám",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                MedCareStatusBadge(text = activeBooking.statusLabel)
                            }
                            Text(
                                text = activeBooking.specialty,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppointmentDetailRow(
                                    icon = Icons.Default.Person,
                                    label = "Bác sĩ",
                                    value = activeBooking.doctorName
                                )
                                AppointmentDetailRow(
                                    icon = Icons.Default.CalendarMonth,
                                    label = "Ngày khám",
                                    value = activeBooking.dateLabel
                                )
                                AppointmentDetailRow(
                                    icon = Icons.Default.AccessTime,
                                    label = "Giờ khám",
                                    value = activeBooking.timeRange
                                )
                                AppointmentDetailRow(
                                    icon = Icons.Default.LocationOn,
                                    label = "Phòng khám",
                                    value = activeBooking.roomName
                                )
                            }
                            Surface(
                                modifier = Modifier.animateContentSize(),
                                color = if (activeBooking.queueNumber != null) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                        shape = CircleShape,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (activeBooking.queueNumber != null) {
                                                    Icons.Default.PeopleAlt
                                                } else {
                                                    Icons.Default.QrCode
                                                },
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                activeBooking.status == AppointmentStatus.IN_PROGRESS -> "Mời bạn vào ${activeBooking.roomName}"
                                                activeBooking.queueNumber != null -> "Số thứ tự ${activeBooking.queueNumber}"
                                                else -> "Chưa lấy số thứ tự"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = when {
                                                activeBooking.status == AppointmentStatus.IN_PROGRESS -> "Bác sĩ đang khám cho bạn"
                                                activeBooking.queueNumber != null && activeBooking.aheadCount == 0 ->
                                                    "Bạn là người tiếp theo, hãy ở gần phòng khám"
                                                activeBooking.queueNumber != null ->
                                                    "Còn ${activeBooking.aheadCount} người phía trước, chờ khoảng ${activeBooking.estimatedWaitMinutes} phút"
                                                activeBooking.canCheckIn -> "Tới phòng khám rồi check-in để nhận số"
                                                else -> "Check-in được từ đầu ngày ${activeBooking.dateLabel}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            homeData.queue?.let { queue ->
                                queue.absentUntil?.let { until ->
                                    AbsenceCountdown(until, activeBooking.roomName, isBusy = isCheckingIn) {
                                        isCheckingIn = true
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                BookingCheckInRepository(context, appointmentRepository = repository)
                                                    .confirmReturned(accountId, activeBooking.appointmentId)
                                            }
                                            isCheckingIn = false
                                            bookingNotice = when (result) {
                                                is BookingActionResult.Success -> ActionNotice(result.message)
                                                is BookingActionResult.Error -> ActionNotice(result.message, isError = true)
                                            }
                                            reloadKey++
                                        }
                                    }
                                }
                                QueueTimelineView(queue)
                            }
                            MedCareTonalButton(
                                text = "Chỉ đường tới phòng khám",
                                icon = Icons.Default.LocationOn,
                                onClick = { onOpenHospitalMap(HospitalMap.forSpecialty(activeBooking.specialty)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            MedCareNotice(notice = bookingNotice, onDismiss = { bookingNotice = null })
                            if (activeBooking.qrPayload.isNotEmpty()) {
                                MedCareTonalButton(
                                    text = if (activeBooking.canCheckIn) "Check-in bằng QR" else "Xem mã QR check-in",
                                    icon = Icons.Default.QrCode,
                                    onClick = {
                                        qrError = null
                                        selectedBookingForQr = activeBooking
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                // Quick Utilities (wraps nicely on small screens & large text)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MedCareSectionHeader(title = "Tiện ích nhanh")
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        maxItemsInEachRow = 3
                    ) {
                        QuickUtilityItem(
                            icon = Icons.Default.Event,
                            label = "Đặt lịch khám",
                            color = MaterialTheme.colorScheme.primary,
                            bg = MaterialTheme.colorScheme.primaryContainer,
                            onClick = onNavigateToBooking,
                            modifier = Modifier.weight(1f)
                        )
                        QuickUtilityItem(
                            icon = Icons.Default.Assignment,
                            label = "Kết quả CLS",
                            color = MaterialTheme.medCareColors.success,
                            bg = MaterialTheme.medCareColors.successContainer,
                            onClick = onNavigateToLabResults,
                            modifier = Modifier.weight(1f)
                        )
                        QuickUtilityItem(
                            icon = Icons.Default.Medication,
                            label = "Đơn thuốc",
                            color = MaterialTheme.colorScheme.primary,
                            bg = MaterialTheme.colorScheme.primaryContainer,
                            onClick = { showPrescriptionsDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                        QuickUtilityItem(
                            icon = Icons.Default.SmartToy,
                            label = "Tư vấn AI",
                            color = MaterialTheme.medCareColors.warning,
                            bg = MaterialTheme.medCareColors.warningContainer,
                            onClick = onOpenTelehealthChat,
                            modifier = Modifier.weight(1f)
                        )
                        QuickUtilityItem(
                            icon = Icons.Default.Map,
                            label = "Sơ đồ bệnh viện",
                            color = MaterialTheme.colorScheme.primary,
                            bg = MaterialTheme.colorScheme.primaryContainer,
                            onClick = { onOpenHospitalMap(activeBooking?.let { HospitalMap.forSpecialty(it.specialty) }) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickUtilityItem(
                            icon = Icons.Default.NearMe,
                            label = "Bệnh viện gần tôi",
                            color = MaterialTheme.medCareColors.success,
                            bg = MaterialTheme.medCareColors.successContainer,
                            onClick = onOpenNearby,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                val currentMedicines = homeData.prescriptions.filter { it.phase() != MedicationPhase.FINISHED }
                // Today's Medication Schedule from Repository
                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Medication,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Thuốc hiện tại",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            MedCareStatusBadge(
                                text = "${currentMedicines.size} thuốc",
                                containerColor = MaterialTheme.medCareColors.successContainer,
                                contentColor = MaterialTheme.medCareColors.onSuccessContainer
                            )
                        }

                        if (currentMedicines.isEmpty()) {
                            Text(
                                text = if (homeData.prescriptions.isEmpty()) "Chưa có đơn thuốc nào được kê cho hồ sơ này."
                                else "Bạn đã uống xong các đơn trước. Mở Đơn thuốc để xem lại.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            currentMedicines.byVisit().forEach { visit ->
                                PrescriptionHeader(visit)
                                visit.forEach { rx ->
                                    MedicationCourse(rx) {
                                        Column {                                            val reminderTimes =
                                                reminderTimesByPrescription[rx.id].orEmpty()
                                            if (reminderTimes.isEmpty()) {
                                                Text(
                                                    text = "Chưa đặt giờ nhắc uống thuốc.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                reminderTimes.forEach { minuteOfDay ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Hằng ngày lúc ${formatMedicationReminderTime(minuteOfDay)}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        TextButton(
                                                            onClick = {
                                                                scope.launch {
                                                                    try {
                                                                        val removed = withContext(Dispatchers.IO) {
                                                                            MedicationReminderManager.remove(
                                                                                context,
                                                                                MedicationReminder(
                                                                                    accountId = accountId,
                                                                                    prescriptionId = rx.id,
                                                                                    medicine = rx.medicine,
                                                                                    minuteOfDay = minuteOfDay
                                                                                )
                                                                            )
                                                                        }
                                                                        if (removed) {
                                                                            reminderTimesByPrescription =
                                                                                reminderTimesByPrescription +
                                                                                    (rx.id to reminderTimes
                                                                                        .filterNot { it == minuteOfDay })
                                                                        }
                                                                    } catch (error: SQLiteException) {
                                                                        reminderMessage =
                                                                            "Không thể xóa giờ nhắc. Vui lòng thử lại. ${error.message.orEmpty()}"
                                                                    }
                                                                }
                                                            }
                                                        ) {
                                                            Text("Xóa")
                                                        }
                                                    }
                                                }
                                            }
                                            MedCareTonalButton(
                                                text = "Thêm giờ nhắc",
                                                onClick = { requestReminderTime(rx) },
                                                modifier = Modifier.fillMaxWidth(),
                                                enabled = accountId > 0L
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                selectedBookingForQr?.let { booking ->
                    AlertDialog(
                        onDismissRequest = { if (!isCheckingIn) selectedBookingForQr = null },
                        title = { Text("Mã check-in ${booking.appointmentCode}") },
                        text = {
                            Column(
                                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val qrBitmap = remember(booking.qrPayload) { createQrBitmap(booking.qrPayload, sizePx = 512) }
                                if (qrBitmap != null) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "Mã QR check-in lịch ${booking.appointmentCode}",
                                        modifier = Modifier.size(220.dp)
                                    )
                                } else {
                                    Text("Không thể tạo mã QR.", color = MaterialTheme.colorScheme.error)
                                }
                                Text(
                                    text = if (booking.canCheckIn) {
                                        "Đưa mã cho nhân viên quét, hoặc tự check-in khi bạn đã có mặt tại phòng khám."
                                    } else {
                                        "Mã dùng được trong ngày khám ${booking.dateLabel}."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                qrError?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                        confirmButton = {
                            if (booking.canCheckIn) {
                                TextButton(
                                    enabled = !isCheckingIn,
                                    onClick = {
                                        isCheckingIn = true
                                        qrError = null
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                BookingCheckInRepository(context, appointmentRepository = repository).checkInWithQr(
                                                    appointmentId = booking.appointmentId,
                                                    patientId = patient.id,
                                                    requestingAccountId = accountId
                                                )
                                            }
                                            isCheckingIn = false
                                            when (result) {
                                                is BookingActionResult.Success -> {
                                                    bookingNotice = ActionNotice(result.message)
                                                    selectedBookingForQr = null
                                                    reloadKey++
                                                }
                                                is BookingActionResult.Error -> qrError = result.message
                                            }
                                        }
                                    }
                                ) { Text(if (isCheckingIn) "Đang check-in..." else "Tôi đã tới, check-in") }
                            }
                        },
                        dismissButton = {
                            TextButton(enabled = !isCheckingIn, onClick = { selectedBookingForQr = null }) { Text("Đóng") }
                        }
                    )
                }
                val latestVitals = homeData.latestVitals
                val bloodPressure = if (
                    latestVitals?.bpSystolic != null && latestVitals.bpDiastolic != null
                ) {
                    "${latestVitals.bpSystolic}/${latestVitals.bpDiastolic}"
                } else {
                    "—"
                }
                val assessments = latestVitals?.let(VitalSigns::assess).orEmpty()

                // Vital Signs Grid
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chỉ số sinh hiệu",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = homeData.vitalsRecordedAt?.takeIf(String::isNotBlank)
                                ?.let { "Đo lúc ${ClinicSchedule.formatDateTime(it)}" }
                                ?: "Chưa có dữ liệu đo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VitalCard(
                            title = "Huyết áp",
                            value = bloodPressure,
                            unit = "mmHg",
                            assessment = assessments.firstOrNull { it.name == "Huyết áp" },
                            modifier = Modifier.weight(1f)
                        )
                        VitalCard(
                            title = "Đường huyết",
                            value = latestVitals?.bloodGlucose.displayVital(),
                            unit = "mmol/L",
                            assessment = assessments.firstOrNull { it.name == "Đường huyết" },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VitalCard(
                            title = "Nhịp tim",
                            value = latestVitals?.pulse?.toString() ?: "—",
                            unit = "lần/phút",
                            assessment = assessments.firstOrNull { it.name == "Mạch" },
                            modifier = Modifier.weight(1f)
                        )
                        VitalCard(
                            title = "Nhiệt độ",
                            value = latestVitals?.temperature.displayVital(),
                            unit = "°C",
                            assessment = assessments.firstOrNull { it.name == "Nhiệt độ" },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (assessments.any { it.level == VitalLevel.ALERT }) {
                        Text(
                            "Có chỉ số ngoài ngưỡng thường gặp. Hỏi bác sĩ của bạn về kết quả này.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                if (showPrescriptionsDialog) {
                    AlertDialog(
                        onDismissRequest = { showPrescriptionsDialog = false },
                        title = { Text("Đơn thuốc điện tử (${patient.fullName})") },
                        text = {
                            if (homeData.prescriptions.isEmpty()) {
                                Text("Hiện chưa có đơn thuốc nào.")
                            } else {
                                Column(
                                    modifier = Modifier.verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    homeData.prescriptions.byVisit().forEach { items ->
                                        PrescriptionHeader(items)
                                        items.forEach { MedicationCourse(it) }
                                    }                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = { showPrescriptionsDialog = false },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Đóng")
                            }
                        }
                    )
                }

                if (showCardQrDialog) {
                    PatientCardQrDialog(patient = patient, onDismiss = { showCardQrDialog = false })
                }
            }
        }
    }

    reminderMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { reminderMessage = null },
            title = { Text("Nhắc uống thuốc") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { reminderMessage = null }) {
                    Text("Đóng")
                }
            }
        )
    }

}

@Composable
internal fun PatientCardQrDialog(patient: Patient, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thẻ Khám Chữa Bệnh") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val qrBitmap = remember(patient.medicalRecordCode) {
                    createQrBitmap(patient.medicalRecordCode, sizePx = 512)
                }
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Mã QR thẻ khám chữa bệnh của ${patient.fullName}",
                        modifier = Modifier.size(220.dp)
                    )
                } else {
                    Text(
                        text = "Không thể tạo mã QR.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "Đưa mã QR này tại quầy tiếp đón hoặc kiosk.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Đóng")
            }
        }
    )
}

@Composable
private fun AppointmentDetailRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 74.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun QuickUtilityItem(
    icon: ImageVector,
    label: String,
    color: Color,
    bg: Color,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .widthIn(min = 68.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(interactionSource, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Surface(
            color = bg,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .pressScale(interactionSource, 0.9f)
                .size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun VitalCard(
    title: String,
    value: String,
    unit: String,
    assessment: VitalAssessment?,
    modifier: Modifier = Modifier
) {
    val status = assessment?.note ?: "Chưa ghi nhận"
    val statusColor = when (assessment?.level) {
        VitalLevel.ALERT -> MaterialTheme.colorScheme.error
        VitalLevel.WATCH -> MaterialTheme.medCareColors.warning
        VitalLevel.NORMAL -> MaterialTheme.medCareColors.success
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    MedCareCard(
        containerColor = MaterialTheme.medCareColors.surfaceSubtle,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor
            )
        }
    }
}

private fun Double?.displayVital(): String =
    this?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "—"

private fun previewPatientHomeData() = PatientHomeData(
    patient = Patient(
        id = 1L,
        accountId = 1L,
        medicalRecordCode = "MR-DEMO-001",
        fullName = "Nguyễn Minh An",
        dateOfBirth = "1995-04-18",
        gender = "Nữ",
        phone = "0900000001",
        address = "123 Hư cấu, Quận 1, TP.HCM"
    ),

    prescriptions = emptyList(),
    bookings = emptyList(),
    latestVitals = Vitals(
        bpSystolic = 125,
        bpDiastolic = 80,
        pulse = 76,
        temperature = 36.7,
        bloodGlucose = 5.4
    ),
    vitalsRecordedAt = "2026-12-08T09:15:00"
)

@Preview(showBackground = true)
@Composable
fun PatientHomeScreenPreview() {
    MedCareTheme {
        PatientHomeScreen()
    }
}
