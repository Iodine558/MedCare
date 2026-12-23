package com.example.medcare.ui.doctor

import android.database.SQLException
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.*
import com.example.medcare.ui.components.*
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class DoctorReportsData(
    val metrics: DoctorReportMetrics,
    val appointments: List<AppointmentDetails>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorReportsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    hasUnreadNotifications: Boolean = false,
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {}
) {
    var period by remember(accountId) { mutableIntStateOf(0) } // 0: Hôm nay, 1: Tháng này, 2: Quý này
    var uiState by remember(accountId) { mutableStateOf<UiState<DoctorReportsData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showAvailability by remember(accountId) { mutableStateOf(false) }
    var toCancel by remember(accountId) { mutableStateOf<AppointmentDetails?>(null) }
    var showPast by remember(accountId) { mutableStateOf(false) }
    var isBusy by remember(accountId) { mutableStateOf(false) }
    var dialogError by remember(accountId) { mutableStateOf<String?>(null) }
    var notice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    AutoRefreshEffect(key = accountId, intervalMillis = 15_000, enabled = repository != null) { reloadKey++ }

    LaunchedEffect(accountId, reloadKey, period) {
        if (repository == null || accountId <= 0L) {
            uiState = UiState.Empty(title = "Chưa đăng nhập", message = "Đăng nhập tài khoản bác sĩ để xem báo cáo.")
            return@LaunchedEffect
        }
        val loaded: UiState<DoctorReportsData> = withContext(Dispatchers.IO) {
            try {
                UiState.Success(
                    DoctorReportsData(
                        repository.getDoctorReportMetrics(accountId, period),
                        repository.getAppointmentsForDoctor(accountId)
                    )
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("DoctorReports", "Could not load doctor reports", error)
                UiState.Error(title = "Không thể tải báo cáo", message = "Vui lòng thử lại sau.")
            }
        }
        if (loaded !is UiState.Error || uiState !is UiState.Success) uiState = loaded
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "Báo cáo & lịch hẹn",
            roleBadge = "Bác sĩ",
            hasAlertNotifications = hasUnreadNotifications,
            showNotificationDot = false,
            onNotificationClick = onNotificationClick,
            onProfileClick = onProfileClick
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareNotice(notice = notice, onDismiss = { notice = null })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Hôm nay", "Tháng này", "Quý này").forEachIndexed { index, label ->
                    MedCareFilterChip(label, period == index, { period = index })
                }
            }
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tổng hợp báo cáo...",
                onRetry = { reloadKey++ }
            ) { data ->
                val metrics = data.metrics
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReportMetricCard("Bệnh nhân đã khám", metrics.examinedPatientsCount.toString(), Icons.Default.Groups, Modifier.weight(1f))
                    ReportMetricCard("Lịch hẹn", metrics.bookedAppointmentsCount.toString(), Icons.Default.CalendarMonth, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReportMetricCard("Thuốc đã kê", metrics.prescriptionsIssuedCount.toString(), Icons.Default.Medication, Modifier.weight(1f))
                    ReportMetricCard("Chỉ định CLS", metrics.labOrdersRequestedCount.toString(), Icons.Default.Science, Modifier.weight(1f))
                }
                ReportMetricCard(
                    "Viện phí đã thanh toán", ClinicLabels.money(metrics.totalRevenueMinor), Icons.Default.Payments, Modifier.fillMaxWidth()
                )
                Text(
                    metrics.calculationFormulaText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Khi chạy dữ liệu mẫu, giờ khám theo lịch cố định của phòng khám nên không cần công bố.
                if (repository?.isRemoteApiEnabled == true) {
                    MedCareTonalButton(
                        text = "Công bố giờ khám",
                        icon = Icons.Default.CalendarMonth,
                        onClick = { showAvailability = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                MedCareTonalButton(
                    text = "Gửi nhắc lịch cho bệnh nhân ngày mai",
                    icon = Icons.Default.NotificationsActive,
                    enabled = !isBusy,
                    onClick = {
                        isBusy = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                BookingCheckInRepository(context, appointmentRepository = repository).remindTomorrow(accountId)
                            }
                            isBusy = false
                            notice = when (result) {
                                is BookingActionResult.Success -> ActionNotice(result.message)
                                is BookingActionResult.Error -> ActionNotice(result.message, true)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                val today = LocalDate.now()
                val (ahead, past) = data.appointments.partition {
                    it.appointment.status in AppointmentStatus.active &&
                        !AppointmentStatus.isMissed(it.appointment.status, it.appointment.time, today)
                }
                MedCareSectionHeader(title = "Lịch hẹn của tôi")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedCareFilterChip("Sắp tới", !showPast, { showPast = false }, count = ahead.size)
                    MedCareFilterChip("Đã qua", showPast, { showPast = true }, count = past.size)
                }
                val listed = if (showPast) past.sortedByDescending { it.appointment.time } else ahead.sortedBy { it.appointment.time }
                if (listed.isEmpty()) {
                    MedCareEmptyState(
                        title = if (showPast) "Chưa có lượt khám nào" else "Chưa có lịch hẹn sắp tới",
                        message = "Lịch bệnh nhân đặt sẽ xuất hiện tại đây.",
                        icon = Icons.Default.CalendarMonth
                    )
                }
                listed.forEach { item ->
                    val appointment = item.appointment
                    MedCareCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.patientName, style = MaterialTheme.typography.titleSmall)
                                Text(ClinicSchedule.formatDateTime(appointment.time), style = MaterialTheme.typography.bodyMedium)
                                appointment.reason?.takeIf(String::isNotBlank)?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            MedCareStatusBadge(text = AppointmentStatus.displayLabel(appointment.status, appointment.time, today))
                            if (!showPast && appointment.status in AppointmentStatus.beforeCheckIn) {
                                IconButton(onClick = {
                                    dialogError = null
                                    toCancel = item
                                }) {
                                    Icon(
                                        Icons.Default.EventBusy,
                                        contentDescription = "Hủy lịch của ${item.patientName}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAvailability) DoctorAvailabilityDialog(accountId, repository) { showAvailability = false }

    toCancel?.let { item ->
        MedCareFormDialog(
            title = "Hủy lịch hẹn?",
            confirmText = "Hủy lịch hẹn",
            isDestructive = true,
            isBusy = isBusy,
            error = dialogError,
            onDismiss = { toCancel = null },
            onConfirm = {
                isBusy = true
                scope.launch {
                    val cancelled = withContext(Dispatchers.IO) {
                        try {
                            repository?.updateAppointmentStatus(accountId, item.appointment.id, AppointmentStatus.CANCELLED) == true
                        } catch (_: ApiException) {
                            false
                        } catch (error: SQLException) {
                            Log.e("DoctorReports", "Could not cancel appointment", error)
                            false
                        }
                    }
                    isBusy = false
                    if (cancelled) {
                        toCancel = null
                        notice = ActionNotice("Đã hủy lịch của ${item.patientName} và báo cho bệnh nhân.")
                        reloadKey++
                    } else {
                        dialogError = "Không hủy được lịch. Trạng thái có thể vừa thay đổi."
                    }
                }
            }
        ) {
            Text("${item.patientName}, ${ClinicSchedule.formatDateTime(item.appointment.time)}. Bệnh nhân sẽ nhận thông báo và khung giờ được mở lại.")
        }
    }
}

@Composable
private fun ReportMetricCard(title: String, value: String, icon: ImageVector, modifier: Modifier = Modifier) {
    MedCareCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorReportsScreenPreview() {
    MedCareTheme { DoctorReportsScreen() }
}
