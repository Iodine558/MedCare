package com.example.medcare.ui.patient

import android.util.Log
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.DoctorReview
import com.example.medcare.data.ReviewRepository
import com.example.medcare.ui.components.ReviewCard
import com.example.medcare.ui.components.ActionNotice
import com.example.medcare.ui.components.AutoRefreshEffect
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareNotice
import java.time.LocalDate
import kotlinx.coroutines.launch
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
    var showHistory by remember(accountId) { mutableStateOf(false) }
    var confirmCancel by remember(accountId) { mutableStateOf(false) }
    var isWorking by remember(accountId) { mutableStateOf(false) }
    var dialogError by remember(accountId) { mutableStateOf<String?>(null) }
    var notice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bookingRepository = remember(context, repository) {
        repository?.let { BookingCheckInRepository(context, appointmentRepository = it) }
    }

    val reviewRepository = remember(context, repository) { repository?.let { ReviewRepository(context, it) } }
    var reviewable by remember(accountId) { mutableStateOf<Set<Long>>(emptySet()) }
    var myReviews by remember(accountId) { mutableStateOf<Map<Long, DoctorReview>>(emptyMap()) }
    var reviewingBooking by remember(accountId) { mutableStateOf<PatientBookingItem?>(null) }

    AutoRefreshEffect(key = accountId, enabled = repository != null && accountId > 0L) { reloadKey++ }

    LaunchedEffect(accountId, reloadKey) {
        val reviews = reviewRepository ?: return@LaunchedEffect
        // Không tải được phần đánh giá thì chỉ ẩn nút, lịch khám vẫn dùng bình thường.
        withContext(Dispatchers.IO) {
            runCatching { reviews.reviewableAppointmentIds(accountId) to reviews.getMine(accountId).associateBy { it.appointmentId } }
        }.onSuccess { (ids, mine) ->
            reviewable = ids
            myReviews = mine
        }
    }

    fun runAction(action: BookingCheckInRepository.() -> BookingActionResult<*>) {
        val bookings = bookingRepository ?: return
        if (isWorking) return
        isWorking = true
        dialogError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { bookings.action() }
            isWorking = false
            confirmCancel = false
            when (result) {
                is BookingActionResult.Success<*> -> {
                    notice = ActionNotice(result.message)
                    selectedBooking = null
                    reloadKey++
                }
                is BookingActionResult.Error -> dialogError = result.message
            }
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
        val loaded: UiState<List<PatientBookingItem>> = withContext(Dispatchers.IO) {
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
                        bookingRepository?.getPatientBookings(
                            patientId = patient.id,
                            requestingAccountId = accountId,
                            includeCancelled = true
                        ).orEmpty()
                    )
                }
            }.getOrElse {
                Log.e("PatientAppointments", "Unable to load appointments account=$accountId", it)
                UiState.Error(
                    title = "Không thể tải lịch khám",
                    message = "Đã xảy ra lỗi khi đọc danh sách lịch khám."
                )
            }
        }
        if (loaded !is UiState.Error || uiState !is UiState.Success) uiState = loaded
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
            val bookingsByDate = bookings.filter { it.status != AppointmentStatus.CANCELLED }.groupBy { it.dateIso }
            val upcoming = bookings.filter { it.isUpcoming }.sortedWith(compareBy({ it.dateIso }, { it.timeRange }))
            val history = bookings.filterNot { it.isUpcoming }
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
                item { MedCareNotice(notice = notice, onDismiss = { notice = null }) }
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
                                                border = if (dateKey == LocalDate.now().toString()) {
                                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                                } else null,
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
                    items(dayBookings, key = { "day-${it.appointmentId}" }) { booking ->
                        BookingCalendarItem(booking, modifier = Modifier.animateItem()) { selectedBooking = booking }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MedCareFilterChip(
                            title = "Sắp tới",
                            count = upcoming.size,
                            selected = !showHistory,
                            onClick = { showHistory = false }
                        )
                        MedCareFilterChip(
                            title = "Lịch sử",
                            count = history.size,
                            selected = showHistory,
                            onClick = { showHistory = true }
                        )
                    }
                }
                val listed = if (showHistory) history else upcoming
                if (listed.isEmpty()) {
                    item {
                        Text(
                            if (showHistory) "Chưa có lượt khám nào đã kết thúc." else "Chưa có lịch khám sắp tới.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(listed, key = { "list-${it.appointmentId}" }) { booking ->
                    BookingCalendarItem(booking, showDate = true, modifier = Modifier.animateItem()) {
                        dialogError = null
                        selectedBooking = booking
                    }
                }
            }
        }
    }

    reviewingBooking?.let { booking ->
        reviewRepository?.let { reviews ->
            ReviewDialog(
                booking = booking,
                accountId = accountId,
                reviews = reviews,
                onDismiss = { reviewingBooking = null },
                onSubmitted = {
                    notice = ActionNotice(it)
                    reviewingBooking = null
                    reloadKey++
                }
            )
        }
    }

    selectedBooking?.let { booking ->
        AlertDialog(
            onDismissRequest = {
                if (!isWorking) {
                    selectedBooking = null
                    confirmCancel = false
                }
            },
            title = { Text(if (confirmCancel) "Hủy lịch khám này?" else "Chi tiết lịch khám") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (confirmCancel) {
                        Text("Khung giờ sẽ được trả lại cho người khác và bác sĩ sẽ nhận thông báo. Bạn không khôi phục được lịch đã hủy.")
                    }
                    dialogError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    DetailLine("Mã lịch", booking.appointmentCode)
                    DetailLine("Bác sĩ", booking.doctorName)
                    DetailLine("Chuyên khoa", booking.specialty)
                    DetailLine("Thời gian", "${booking.dateLabel} • ${booking.timeRange}")
                    DetailLine("Phòng khám", booking.roomName)
                    DetailLine("Trạng thái", booking.statusLabel)
                    DetailLine("Lý do khám", booking.reason)
                    booking.queueNumber?.let {
                        DetailLine("Số thứ tự", "#$it")
                    }
                    if (booking.aheadCount > 0) {
                        DetailLine("Người đang chờ trước", booking.aheadCount.toString())
                    }
                    myReviews[booking.appointmentId]?.let { review ->
                        ReviewCard(review, title = "Đánh giá của bạn", vault = reviewRepository?.media, showStatus = true)
                    }
                }
            },
            confirmButton = {
                when {
                    confirmCancel -> TextButton(
                        enabled = !isWorking,
                        onClick = { runAction { cancelByPatient(booking.appointmentId, accountId) } }
                    ) {
                        Text(if (isWorking) "Đang hủy..." else "Hủy lịch", color = MaterialTheme.colorScheme.error)
                    }
                    booking.canCheckIn -> TextButton(
                        enabled = !isWorking,
                        onClick = {
                            runAction {
                                val patientId = repository?.getPatientByAccountId(accountId)?.id ?: -1L
                                checkInWithQr(booking.appointmentId, patientId, accountId)
                            }
                        }
                    ) { Text(if (isWorking) "Đang check-in..." else "Tôi đã tới, check-in") }
                    booking.appointmentId in reviewable -> TextButton(
                        onClick = {
                            reviewingBooking = booking
                            selectedBooking = null
                        }
                    ) { Text("Đánh giá bác sĩ") }
                }
            },
            dismissButton = {
                Row {
                    if (!confirmCancel && booking.canCancel) {
                        TextButton(enabled = !isWorking, onClick = { confirmCancel = true }) {
                            Text("Hủy lịch", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(
                        enabled = !isWorking,
                        onClick = { if (confirmCancel) confirmCancel = false else selectedBooking = null }
                    ) { Text(if (confirmCancel) "Giữ lịch" else "Đóng") }
                }
            }
        )
    }
}

@Composable
private fun BookingCalendarItem(
    booking: PatientBookingItem,
    modifier: Modifier = Modifier,
    showDate: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Button
                contentDescription = "Lịch ${booking.timeRange}, ${booking.doctorName}, " +
                    booking.statusLabel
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
                    text = listOfNotNull(booking.dateLabel.takeIf { showDate }, booking.statusLabel, booking.appointmentCode)
                        .joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (booking.isMissed || booking.status == AppointmentStatus.CANCELLED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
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

@Preview(showBackground = true)
@Composable
private fun PatientAppointmentsScreenPreview() {
    MedCareTheme {
        PatientAppointmentsScreen()
    }
}
