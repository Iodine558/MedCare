package com.example.medcare.ui.patient

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.Build
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.PeopleAlt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.VideoCall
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
import com.example.medcare.data.AppointmentDetails
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.MedicationReminder
import com.example.medcare.data.MedicationReminderManager
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientBookingItem
import com.example.medcare.data.Prescription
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

data class PatientHomeData(
    val patient: Patient,
    val nextAppointment: AppointmentDetails?,
    val prescriptions: List<Prescription>,
    val bookings: List<PatientBookingItem> = emptyList(),
    val medicationReminders: List<MedicationReminder> = emptyList()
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
    onOpenTelehealthChat: () -> Unit = {}
) {
    var uiState by remember(accountId) { mutableStateOf<UiState<PatientHomeData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showPrescriptionsDialog by remember(accountId) { mutableStateOf(false) }
    var showCardQrDialog by remember(accountId) { mutableStateOf(false) }
    var notificationMessage by remember(accountId) { mutableStateOf<String?>(null) }
    var selectedBookingForQr by remember(accountId) { mutableStateOf<PatientBookingItem?>(null) }
    var bookingActionMessage by remember(accountId) { mutableStateOf<String?>(null) }
    var isCheckingIn by remember(accountId) { mutableStateOf(false) }
    var resolvedPatientId by remember(accountId) { mutableStateOf<Long?>(null) }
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

    LaunchedEffect(accountId, repository) {
        if (repository == null || accountId < 0L) return@LaunchedEffect
        while (isActive) {
            delay(3_000)
            reloadKey++
        }
    }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewPatientHomeData())
            return@LaunchedEffect
        }
        if (uiState !is UiState.Success) {
            uiState = UiState.Loading
        }
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientByAccountId(accountId)
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ bệnh nhân",
                        message = "Tài khoản này chưa được liên kết hồ sơ bệnh án.",
                        actionLabel = "Tải lại"
                    )
                } else {
                    val appointments = repository.getAppointmentDetailsForPatient(patient.id, accountId)
                    val prescriptions = repository.getPrescriptionsForPatient(patient.id, accountId)
                    val medicationReminders =
                        MedicationReminderManager.getForAccount(context, accountId)
                    val bookings = BookingCheckInRepository(
                        context,
                        appointmentRepository = repository
                    )
                        .getPatientBookings(patient.id, accountId)
                    UiState.Success(
                        PatientHomeData(
                            patient = patient,
                            nextAppointment = appointments.firstOrNull {
                                it.appointment.status !in setOf("DA_HUY", "HOAN_THANH")
                            },
                            prescriptions = prescriptions,
                            bookings = bookings,
                            medicationReminders = medicationReminders
                        )
                    )
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải trang chủ",
                    message = "Đã xảy ra lỗi khi đọc dữ liệu hồ sơ bệnh nhân.",
                    isOffline = !isOnline
                )
            }
        }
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
            onNotificationClick = {
                notificationMessage = "Bạn có lịch nhắc tái khám và kết quả xét nghiệm mới."
            },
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
                resolvedPatientId = patient.id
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
                if (homeData.nextAppointment != null) {
                    val appt = homeData.nextAppointment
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
                                        text = "Lịch khám sắp tới",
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
                                        text = appt.appointment.code,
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
                                            text = formatAppointmentDateTime(appt.appointment.time),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = appt.appointment.reason?.takeIf { it.isNotBlank() }
                                        ?: "Khám theo lịch hẹn",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Bác sĩ: ${appt.doctorName}",
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Chuyên khoa: ${appt.doctorSpecialty ?: "Đa khoa"}",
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
                                    icon = Icons.Default.Directions,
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

                val activeBooking = homeData.bookings.firstOrNull {
                    it.status !in setOf("DA_HUY", "HOAN_THANH")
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
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Lịch khám của bạn",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Thông tin lịch hẹn và check-in",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                MedCareStatusBadge(
                                    text = when (activeBooking.status) {
                                        "DA_CHECK_IN" -> "Đã check-in"
                                        "DANG_KHAM" -> "Đang khám"
                                        else -> "Đã xác nhận"
                                    }
                                )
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
                                            text = if (activeBooking.queueNumber != null) {
                                                "Đang ở trong hàng đợi"
                                            } else {
                                                "Chưa lấy số thứ tự"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (activeBooking.queueNumber != null) {
                                                "Số ${activeBooking.queueNumber} • Còn ${activeBooking.aheadCount} người phía trước"
                                            } else {
                                                "Check-in để nhận số và theo dõi lượt khám"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            bookingActionMessage?.let { message ->
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            MedCareTonalButton(
                                text = if (activeBooking.queueNumber == null) "Check-in bằng QR" else "Mở mã QR",
                                icon = Icons.Default.QrCode,
                                onClick = { selectedBookingForQr = activeBooking },
                                modifier = Modifier.fillMaxWidth()
                            )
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
                        maxItemsInEachRow = 4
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
                            icon = Icons.Default.VideoCall,
                            label = "Tư vấn AI",
                            color = MaterialTheme.medCareColors.warning,
                            bg = MaterialTheme.medCareColors.warningContainer,
                            onClick = onOpenTelehealthChat,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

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
                                    text = "Đơn thuốc hiện tại",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            MedCareStatusBadge(
                                text = "${homeData.prescriptions.size} thuốc",
                                containerColor = MaterialTheme.medCareColors.successContainer,
                                contentColor = MaterialTheme.medCareColors.onSuccessContainer
                            )
                        }

                        if (homeData.prescriptions.isEmpty()) {
                            Text(
                                text = "Chưa có đơn thuốc nào được kê cho hồ sơ này.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            homeData.prescriptions.forEach { rx ->
                                Surface(
                                    color = MaterialTheme.medCareColors.surfaceSubtle,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "${rx.medicine} (${rx.dosage ?: ""})",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = rx.instructions ?: "Theo hướng dẫn bác sĩ",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (!rx.doctorName.isNullOrBlank()) {
                                                Text(
                                                    text = "Kê bởi ${rx.doctorName}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            val reminderTimes =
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

                            selectedBookingForQr?.let { booking ->
                                AlertDialog(
                                    onDismissRequest = {
                                        if (!isCheckingIn) selectedBookingForQr = null
                                    },
                                    icon = { Icon(Icons.Default.QrCode, contentDescription = "Mã QR check-in") },
                                    title = { Text("Check-in lịch ${booking.appointmentCode}") },
                                    text = {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            val qrBitmap = remember(booking.qrPayload) {
                                                createQrBitmap(booking.qrPayload, sizePx = 512)
                                            }
                                            if (qrBitmap != null) {
                                                Image(
                                                    bitmap = qrBitmap.asImageBitmap(),
                                                    contentDescription = "Mã QR check-in lịch ${booking.appointmentCode}",
                                                    modifier = Modifier
                                                        .size(220.dp)
                                                )
                                            } else {
                                                Text(
                                                    text = "Không thể tạo mã QR.",
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                            Text(
                                                text = "Dùng mã QR này tại kiosk tiếp đón để check-in.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(
                                            enabled = !isCheckingIn && booking.queueNumber == null,
                                            onClick = {
                                                scope.launch {
                                                    isCheckingIn = true
                                                    bookingActionMessage = null
                                                    try {
                                                        val patientId = resolvedPatientId
                                                            ?: throw IllegalStateException("Không tìm thấy hồ sơ bệnh nhân.")
                                                        val result = withContext(Dispatchers.IO) {
                                                            BookingCheckInRepository(context).checkInWithQr(
                                                                appointmentId = booking.appointmentId,
                                                                patientId = patientId,
                                                                requestingAccountId = accountId
                                                            )
                                                        }
                                                        when (result) {
                                                            is BookingActionResult.Success -> {
                                                                bookingActionMessage = result.message
                                                                selectedBookingForQr = null
                                                                reloadKey++
                                                            }
                                                            is BookingActionResult.Error -> {
                                                                bookingActionMessage = result.message
                                                            }
                                                        }
                                                    } catch (exception: Exception) {
                                                        bookingActionMessage = exception.message
                                                            ?: "Không thể hoàn tất check-in. Vui lòng thử lại."
                                                    } finally {
                                                        isCheckingIn = false
                                                    }
                                                }
                                            }
                                        ) {
                                            Text(if (isCheckingIn) "Đang check-in..." else "Xác nhận check-in")
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(
                                            enabled = !isCheckingIn,
                                            onClick = { selectedBookingForQr = null }
                                        ) {
                                            Text("Đóng")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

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
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Ghi nhận gần nhất",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VitalCard(
                            title = "Huyết áp",
                            value = "125/80",
                            unit = "mmHg",
                            status = "Ổn định",
                            statusColor = MaterialTheme.medCareColors.success,
                            modifier = Modifier.weight(1f)
                        )
                        VitalCard(
                            title = "Đường huyết đói",
                            value = "5.4",
                            unit = "mmol/L",
                            status = "Bình thường",
                            statusColor = MaterialTheme.medCareColors.success,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VitalCard(
                            title = "Nhịp tim",
                            value = "76",
                            unit = "bpm",
                            status = "Ổn định",
                            statusColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        VitalCard(
                            title = "Nhiệt độ",
                            value = "36.7",
                            unit = "°C",
                            status = "Bình thường",
                            statusColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Doctor Advice
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedCareSectionHeader(title = "Lời khuyên từ Bác sĩ")
                    AdviceCard(
                        category = "HÔ HẤP & MIỄN DỊCH",
                        title = "Phòng ngừa các bệnh hô hấp cấp tính thời điểm giao mùa",
                        meta = "BS. Lê Thu Hà • 4 phút đọc",
                        categoryColor = MaterialTheme.colorScheme.primary
                    )
                    AdviceCard(
                        category = "TIM MẠCH & DINH DƯỠNG",
                        title = "Chế độ ăn giảm muối và duy trì huyết áp an toàn tại nhà",
                        meta = "Khoa Dinh Dưỡng Lâm Sàng • 6 phút đọc",
                        categoryColor = MaterialTheme.medCareColors.warning
                    )
                }

                if (showPrescriptionsDialog) {
                    AlertDialog(
                        onDismissRequest = { showPrescriptionsDialog = false },
                        title = { Text("Đơn thuốc điện tử (${patient.fullName})") },
                        text = {
                            if (homeData.prescriptions.isEmpty()) {
                                Text("Hiện chưa có đơn thuốc nào.")
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    homeData.prescriptions.forEach { rx ->
                                        Text(
                                            text = "• ${rx.medicine} (${rx.dosage ?: "-"}): ${rx.instructions ?: ""}",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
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

    notificationMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { notificationMessage = null },
            title = { Text("Thông báo sức khỏe") },
            text = { Text(msg) },
            confirmButton = {
                MedCarePrimaryButton(
                    text = "Đã hiểu",
                    onClick = { notificationMessage = null }
                )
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

private fun createQrBitmap(payload: String, sizePx: Int): Bitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M
        )
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.WHITE)
            for (x in 0 until matrix.width) {
                for (y in 0 until matrix.height) {
                    if (matrix[x, y]) setPixel(x, y, android.graphics.Color.BLACK)
                }
            }
        }
    }.getOrNull()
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

private fun formatAppointmentDateTime(value: String): String {
    val normalized = value.replace("T", " ")
    val parts = normalized.split(" ", limit = 2)
    val date = parts.firstOrNull()?.split("-")?.let { dateParts ->
        if (dateParts.size == 3) {
            "${dateParts[2]}/${dateParts[1]}/${dateParts[0]}"
        } else {
            dateParts.joinToString("-")
        }
    } ?: normalized
    return if (parts.size > 1) "$date • ${parts[1]}" else date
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
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.widthIn(min = 68.dp)
    ) {
        Surface(
            onClick = onClick,
            color = bg,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .size(56.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = label
                }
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
    status: String,
    statusColor: Color,
    modifier: Modifier = Modifier
) {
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

@Composable
fun AdviceCard(
    category: String,
    title: String,
    meta: String,
    categoryColor: Color
) {
    MedCareCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Article,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = category,
                    style = MaterialTheme.typography.labelSmall,
                    color = categoryColor
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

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
    nextAppointment = null,
    prescriptions = emptyList(),
    bookings = emptyList()
)

@Preview(showBackground = true)
@Composable
fun PatientHomeScreenPreview() {
    MedCareTheme {
        PatientHomeScreen()
    }
}
