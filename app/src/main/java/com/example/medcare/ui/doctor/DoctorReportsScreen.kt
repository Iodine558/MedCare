package com.example.medcare.ui.doctor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AppointmentDetails
import com.example.medcare.data.MedCareRepository
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DoctorReportsData(
    val totalPatients: Int,
    val appointments: List<AppointmentDetails>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorReportsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {}
) {
    var dateFilter by remember(accountId) { mutableIntStateOf(0) }
    var autoReminder by remember(accountId) { mutableStateOf(true) }
    var uiState by remember(accountId) { mutableStateOf<UiState<DoctorReportsData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(DoctorReportsData(totalPatients = 2, appointments = emptyList()))
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val patients = repository.getPatientOverviewsForDoctor(accountId)
                val appointments = repository.getAppointmentsForDoctor(accountId)
                UiState.Success(DoctorReportsData(patients.size, appointments))
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải báo cáo",
                    message = "Vui lòng thử lại sau."
                )
            }
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "Báo Cáo & Lịch",
            roleBadge = "Bác sĩ",
            hasAlertNotifications = true,
            notificationContentDescription = "Thông báo ca trực",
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
                loadingMessage = "Đang tổng hợp báo cáo và lịch hẹn...",
                onRetry = { reloadKey++ }
            ) { data ->
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Hôm nay", "Tháng này", "Quý này").forEachIndexed { idx, label ->
                        MedCareFilterChip(
                            title = label,
                            selected = dateFilter == idx,
                            onClick = { dateFilter = idx }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReportMetricCard(
                        title = "Bệnh nhân quản lý",
                        value = "${data.totalPatients} BN",
                        subtitle = "Đồng bộ EMR",
                        icon = Icons.Default.Groups,
                        modifier = Modifier.weight(1f)
                    )
                    ReportMetricCard(
                        title = "Lịch hẹn phụ trách",
                        value = "${data.appointments.size} lịch",
                        subtitle = "Theo ca trực",
                        icon = Icons.Default.LocalHospital,
                        modifier = Modifier.weight(1f)
                    )
                }

                MedCareSectionHeader(title = "Lịch hẹn của tôi")
                if (data.appointments.isEmpty()) {
                    MedCareEmptyState(
                        title = "Chưa có lịch hẹn nào",
                        message = "Lịch hẹn khám mới từ bệnh nhân sẽ xuất hiện tại đây.",
                        icon = Icons.Default.CalendarMonth
                    )
                } else {
                    data.appointments.forEach { appt ->
                        MedCareCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = CircleShape,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = appt.patientName.take(1),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(appt.patientName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "${appt.appointment.time.replace("T", " ")} • ${appt.appointment.reason ?: ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                MedCareStatusBadge(text = appt.appointment.status)
                            }
                        }
                    }
                }

                MedCareCard(containerColor = MaterialTheme.medCareColors.surfaceSubtle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Nhắc hẹn tự động trước 24h",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Gửi thông báo tới bệnh nhân có lịch khám",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = autoReminder,
                            onCheckedChange = { autoReminder = it }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportMetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    MedCareCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.medCareColors.success
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorReportsScreenPreview() {
    MedCareTheme {
        DoctorReportsScreen()
    }
}
