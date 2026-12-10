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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Allergy
import com.example.medcare.data.Appointment
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientRecordOverview
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSearchField
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorPatientRecordsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onOpenPatientExam: (Long) -> Unit = {}
) {
    var searchQuery by remember(accountId) { mutableStateOf("") }
    var selectedFilter by remember(accountId) { mutableIntStateOf(0) } // 0: Tất cả, 1: Có dị ứng, 2: Chờ khám
    var uiState by remember(accountId) { mutableStateOf<UiState<List<PatientRecordOverview>>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewOverviews())
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val items = repository.getPatientOverviewsForDoctor(accountId)
                if (items.isEmpty()) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ bệnh nhân",
                        message = "Chưa có bệnh nhân nào trong hệ thống."
                    )
                } else {
                    UiState.Success(items)
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải danh sách hồ sơ",
                    message = "Đã xảy ra lỗi khi truy vấn dữ liệu bệnh nhân."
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
            roleSubtitle = "Hồ Sơ Bệnh Nhân",
            roleBadge = "Bác sĩ",
            hasAlertNotifications = true,
            notificationContentDescription = "Thông báo khẩn cấp",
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
                loadingMessage = "Đang tải hồ sơ bệnh nhân...",
                onRetry = { reloadKey++ }
            ) { overviews ->
                MedCareSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Mã hồ sơ, SĐT hoặc họ tên...",
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Xóa tìm kiếm",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                )

                val allergyCount = overviews.count { it.allergies.isNotEmpty() }
                val pendingCount = overviews.count { it.latestAppointment?.status == "CHO_KHAM" }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareFilterChip(
                        title = "Tất cả",
                        count = overviews.size,
                        selected = selectedFilter == 0,
                        onClick = { selectedFilter = 0 }
                    )
                    MedCareFilterChip(
                        title = "Có dị ứng",
                        count = allergyCount,
                        selected = selectedFilter == 1,
                        isAlert = true,
                        onClick = { selectedFilter = 1 }
                    )
                    MedCareFilterChip(
                        title = "Chờ khám",
                        count = pendingCount,
                        selected = selectedFilter == 2,
                        onClick = { selectedFilter = 2 }
                    )
                }

                val q = searchQuery.trim().lowercase()
                val filtered = overviews.filter { item ->
                    val matchFilter = when (selectedFilter) {
                        1 -> item.allergies.isNotEmpty()
                        2 -> item.latestAppointment?.status == "CHO_KHAM"
                        else -> true
                    }
                    val matchSearch = q.isBlank() ||
                        item.patient.fullName.lowercase().contains(q) ||
                        item.patient.medicalRecordCode.lowercase().contains(q) ||
                        (item.patient.phone?.lowercase()?.contains(q) == true)
                    matchFilter && matchSearch
                }

                if (filtered.isEmpty()) {
                    MedCareEmptyState(
                        title = "Không tìm thấy bệnh nhân",
                        message = "Không có hồ sơ nào khớp với điều kiện tìm kiếm hiện tại.",
                        icon = Icons.Default.SearchOff,
                        actionLabel = "Xóa bộ lọc",
                        onAction = {
                            searchQuery = ""
                            selectedFilter = 0
                        }
                    )
                } else {
                    filtered.forEach { overview ->
                        DoctorPatientOverviewCard(
                            overview = overview,
                            onOpenEmr = { onOpenPatientExam(overview.patient.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DoctorPatientOverviewCard(
    overview: PatientRecordOverview,
    onOpenEmr: () -> Unit
) {
    val patient = overview.patient
    val statusText = overview.latestAppointment?.status ?: "ĐANG THEO DÕI"

    MedCareCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = patient.fullName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${patient.medicalRecordCode} • ${patient.gender ?: "-"} • ${patient.dateOfBirth ?: "-"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                MedCareStatusBadge(
                    text = statusText,
                    containerColor = MaterialTheme.medCareColors.infoContainer,
                    contentColor = MaterialTheme.medCareColors.onInfoContainer
                )
            }

            if (overview.allergies.isNotEmpty()) {
                val allergySummary = overview.allergies.joinToString(", ") {
                    "${it.substance} (${it.severity})"
                }
                MedCareAlertBanner(
                    icon = Icons.Default.Warning,
                    title = "CẢNH BÁO DỊ ỨNG",
                    message = allergySummary
                )
            }

            if (overview.latestAppointment != null) {
                Text(
                    text = "Lịch hẹn: ${overview.latestAppointment.time.replace("T", " ")} • ${overview.latestAppointment.reason ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val latestDiagnosis = overview.latestEncounter?.diagnosis
            if (!latestDiagnosis.isNullOrBlank()) {
                Text(
                    text = "Chẩn đoán gần nhất: $latestDiagnosis",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            MedCarePrimaryButton(
                text = "Mở EMR & Khám bệnh",
                icon = Icons.Default.Visibility,
                onClick = onOpenEmr,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun previewOverviews() = listOf(
    PatientRecordOverview(
        patient = Patient(1L, 1L, "MR-DEMO-001", "Nguyễn Minh An", "1995-04-18", "Nữ", "0900000001", null),
        allergies = listOf(Allergy(1L, 1L, "Penicillin", "Phát ban", "Cao")),
        latestAppointment = Appointment(1L, "APT-DEMO-001", 1L, 1L, "2026-12-08T09:00:00", "DA_XAC_NHAN", "Khám định kỳ"),
        latestEncounter = null
    )
)

@Preview(showBackground = true)
@Composable
fun DoctorPatientRecordsScreenPreview() {
    MedCareTheme {
        DoctorPatientRecordsScreen()
    }
}
