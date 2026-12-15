package com.example.medcare.ui.patient

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.PatientBookingItem
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun PatientAppointmentsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    hasUnreadNotifications: Boolean = false
) {
    var uiState by remember(accountId) {
        mutableStateOf<UiState<List<PatientBookingItem>>>(UiState.Loading)
    }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var displayedMonth by remember(accountId) {
        mutableStateOf(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) })
    }
    var selectedDate by remember(accountId) {
        mutableStateOf(Calendar.getInstance())
    }
    var selectedBooking by remember(accountId) { mutableStateOf<PatientBookingItem?>(null) }
    val context = LocalContext.current

    LaunchedEffect(accountId, repository) {
        if (repository == null || accountId < 0L) return@LaunchedEffect
        while (isActive) {
            delay(3_000)
            reloadKey++
        }
    }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(emptyList())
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
                    UiState.Success(
                        BookingCheckInRepository(
                            context,
                            appointmentRepository = repository
                        ).getPatientBookings(
                            patientId = patient.id,
                            requestingAccountId = accountId,
                            includeCancelled = false
                        )
                    )
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải lịch khám",
                    message = "Đã xảy ra lỗi khi đọc danh sách lịch khám."
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        MedCareTopBar(
            roleSubtitle = "LỊCH KHÁM",
            onNotificationClick = onNotificationClick,
            showNotificationDot = hasUnreadNotifications,
            onProfileClick = onProfileClick
        )
        MedCareStateContent(
            state = uiState,
            loadingMessage = "Đang tải lịch khám...",
            onRetry = { reloadKey++ }
        ) { bookings ->
            val upcomingBookings = bookings.filter {
                it.status !in setOf("DA_HUY", "HOAN_THANH")
            }
            val bookingsByDate = upcomingBookings.groupBy { it.dateLabel.take(10) }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    MedCareCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                MedCareSectionHeader(title = "Lịch khám của tôi")
                                Text(
                                    text = "Chọn một ngày để xem các buổi khám đã đặt.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        displayedMonth = (displayedMonth.clone() as Calendar).apply {
                                            add(Calendar.MONTH, -1)
                                        }
                                        selectedDate = (displayedMonth.clone() as Calendar)
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = "Tháng trước"
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Tháng trước"
                                    )
                                }
                                Text(
                                    text = monthTitle(displayedMonth),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IconButton(
                                    onClick = {
                                        displayedMonth = (displayedMonth.clone() as Calendar).apply {
                                            add(Calendar.MONTH, 1)
                                        }
                                        selectedDate = (displayedMonth.clone() as Calendar)
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = "Tháng sau"
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = "Tháng sau"
                                    )
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN").forEach { day ->
                                    Text(
                                        text = day,
                                        modifier = Modifier.weight(1f),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            val days = monthCalendarDays(displayedMonth)
                            days.chunked(7).forEach { week ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    week.forEach { day ->
                                        if (day == null) {
                                            Spacer(modifier = Modifier.weight(1f).height(44.dp))
                                        } else {
                                            val date = (displayedMonth.clone() as Calendar).apply {
                                                set(Calendar.DAY_OF_MONTH, day)
                                            }
                                            val dateKey = calendarDateKey(date)
                                            val appointmentCount = bookingsByDate[dateKey]?.size ?: 0
                                            val isSelected = calendarDateKey(selectedDate) == dateKey
                                            Surface(
                                                onClick = { selectedDate = date },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp)
                                                    .padding(2.dp)
                                                    .semantics {
                                                        role = Role.Button
                                                        contentDescription = if (appointmentCount == 1) {
                                                            "$day, 1 lịch khám"
                                                        } else {
                                                            "$day, $appointmentCount lịch khám"
                                                        }
                                                    },
                                                shape = MaterialTheme.shapes.small,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surface
                                                }
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    Text(
                                                        text = day.toString(),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        }
                                                    )
                                                    if (appointmentCount > 0) {
                                                        Spacer(
                                                            modifier = Modifier
                                                                .size(5.dp)
                                                                .background(
                                                                    color = if (isSelected) {
                                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                                    } else {
                                                                        MaterialTheme.colorScheme.primary
                                                                    },
                                                                    shape = CircleShape
                                                                )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    MedCareSectionHeader(title = dateTitle(selectedDate))
                }
                val dayBookings = bookingsByDate[calendarDateKey(selectedDate)].orEmpty()
                    .sortedBy { it.timeRange }
                if (dayBookings.isEmpty()) {
                    item {
                        MedCareEmptyState(
                            title = "Không có lịch khám",
                            message = "Bạn chưa đặt lịch khám vào ngày này.",
                            actionLabel = null
                        )
                    }
                } else {
                    items(dayBookings, key = { it.appointmentId }) { booking ->
                        BookingCalendarItem(booking) { selectedBooking = booking }
                    }
                }
            }
        }
    }

    selectedBooking?.let { booking ->
        AlertDialog(
            onDismissRequest = { selectedBooking = null },
            title = { Text("Chi tiết lịch khám") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailLine("Mã lịch", booking.appointmentCode)
                    DetailLine("Bác sĩ", booking.doctorName)
                    DetailLine("Chuyên khoa", booking.specialty)
                    DetailLine("Thời gian", "${booking.dateLabel} • ${booking.timeRange}")
                    DetailLine("Phòng khám", booking.roomName)
                    DetailLine("Trạng thái", appointmentStatusLabel(booking.status))
                    DetailLine("Lý do khám", booking.reason)
                    booking.queueNumber?.let {
                        DetailLine("Số thứ tự", "#$it")
                    }
                    if (booking.aheadCount > 0) {
                        DetailLine("Người đang chờ trước", booking.aheadCount.toString())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedBooking = null }) {
                    Text("Đóng")
                }
            }
        )
    }
}

@Composable
private fun BookingCalendarItem(
    booking: PatientBookingItem,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Button
                contentDescription = "Lịch ${booking.timeRange}, ${booking.doctorName}, " +
                    appointmentStatusLabel(booking.status)
            },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = booking.timeRange.substringBefore(" - "),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = booking.doctorName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = booking.specialty,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${booking.appointmentCode} • ${appointmentStatusLabel(booking.status)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun monthCalendarDays(month: Calendar): List<Int?> {
    val firstDay = (month.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val leadingDays = (firstDay.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val days = mutableListOf<Int?>()
    repeat(leadingDays) { days.add(null) }
    for (day in 1..firstDay.getActualMaximum(Calendar.DAY_OF_MONTH)) {
        days.add(day)
    }
    while (days.size % 7 != 0) days.add(null)
    return days
}

private fun monthTitle(month: Calendar): String =
    SimpleDateFormat("MMMM yyyy", Locale.forLanguageTag("vi-VN")).format(month.time)

private fun dateTitle(date: Calendar): String =
    SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.forLanguageTag("vi-VN")).format(date.time)

private fun calendarDateKey(date: Calendar): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date.time)

private fun appointmentStatusLabel(status: String): String = when (status) {
    "DA_DAT" -> "Đã đặt"
    "DA_XAC_NHAN", "CHO_KHAM" -> "Đã xác nhận"
    "DA_CHECK_IN" -> "Đã check-in"
    "DANG_KHAM" -> "Đang khám"
    "HOAN_THANH" -> "Hoàn thành"
    "DA_HUY" -> "Đã hủy"
    else -> status
}

@Preview(showBackground = true)
@Composable
private fun PatientAppointmentsScreenPreview() {
    MedCareTheme {
        PatientAppointmentsScreen()
    }
}
