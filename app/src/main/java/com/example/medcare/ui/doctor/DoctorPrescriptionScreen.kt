package com.example.medcare.ui.doctor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Allergy
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.Prescription
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSearchField
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DoctorPrescriptionData(
    val patient: Patient,
    val allergies: List<Allergy>,
    val prescriptions: List<Prescription>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorPrescriptionScreen(
    accountId: Long = -1L,
    selectedPatientId: Long? = null,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {}
) {
    var drugSearch by remember(accountId) { mutableStateOf("") }
    var selectedFilter by remember(accountId) { mutableIntStateOf(0) }
    var uiState by remember(accountId, selectedPatientId) { mutableStateOf<UiState<DoctorPrescriptionData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showAddRxDialog by remember(accountId) { mutableStateOf(false) }
    var medicineInput by remember(accountId) { mutableStateOf("") }
    var dosageInput by remember(accountId) { mutableStateOf("") }
    var instructionsInput by remember(accountId) { mutableStateOf("") }
    var allergyWarning by remember(accountId) { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(accountId, selectedPatientId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(
                DoctorPrescriptionData(
                    patient = Patient(
                        id = 1L,
                        accountId = 1L,
                        medicalRecordCode = "MR-DEMO-001",
                        fullName = "Nguyễn Minh An",
                        dateOfBirth = "1995-04-18",
                        gender = "Nữ",
                        phone = "0900000001",
                        address = null
                    ),
                    allergies = listOf(Allergy(1L, 1L, "Penicillin", "Phát ban", "Cao")),
                    prescriptions = listOf(
                        Prescription(1L, "RX-DEMO-001", 1L, 1L, 1L, "Vitamin C", "500mg/ngày", "Uống sau bữa sáng")
                    )
                )
            )
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val targetId = selectedPatientId
                    ?: repository.getPatientOverviewsForDoctor(accountId).firstOrNull()?.patient?.id
                val patient = targetId?.let { repository.getPatientForRequest(accountId, it) }
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa chọn bệnh nhân",
                        message = "Vui lòng chọn bệnh nhân từ Hồ sơ BN trước khi kê đơn."
                    )
                } else {
                    UiState.Success(
                        DoctorPrescriptionData(
                            patient = patient,
                            allergies = repository.getAllergiesForPatient(patient.id, accountId),
                            prescriptions = repository.getPrescriptionsForPatient(patient.id, accountId)
                        )
                    )
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải đơn thuốc",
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
            roleSubtitle = "Kê đơn thuốc",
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
                loadingMessage = "Đang tải thông tin kê đơn...",
                onRetry = { reloadKey++ }
            ) { data ->
                val patient = data.patient

                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(44.dp)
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
                                Text(patient.fullName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Mã HS: ${patient.medicalRecordCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            MedCareStatusBadge(text = "${data.prescriptions.size} thuốc")
                        }

                        if (data.allergies.isNotEmpty()) {
                            MedCareAlertBanner(
                                icon = Icons.Default.Warning,
                                title = "LƯU Ý DỊ ỨNG",
                                message = data.allergies.joinToString(", ") { "${it.substance} (${it.severity})" }
                            )
                        }
                    }
                }

                MedCareSearchField(
                    value = drugSearch,
                    onValueChange = { drugSearch = it },
                    placeholder = "Lọc thuốc trong đơn..."
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Tất cả", "Đường uống", "Khác").forEachIndexed { idx, label ->
                        MedCareFilterChip(
                            title = label,
                            selected = selectedFilter == idx,
                            onClick = { selectedFilter = idx }
                        )
                    }
                }

                MedCareSectionHeader(title = "Danh sách thuốc đã kê")

                val q = drugSearch.trim().lowercase()
                val filteredRx = data.prescriptions.filter { rx ->
                    q.isBlank() || rx.medicine.lowercase().contains(q)
                }

                if (filteredRx.isEmpty()) {
                    MedCareEmptyState(
                        title = "Chưa có thuốc phù hợp",
                        message = "Nhấn 'Thêm thuốc mới' để kê đơn cho bệnh nhân.",
                        icon = Icons.Default.LocalPharmacy
                    )
                } else {
                    filteredRx.forEachIndexed { idx, rx ->
                        MedCareCard {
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
                                        text = "${idx + 1}. ${rx.medicine}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    MedCareStatusBadge(text = rx.dosage ?: "-")
                                }
                                Surface(
                                    color = MaterialTheme.medCareColors.surfaceSubtle,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = rx.instructions ?: "Theo chỉ định bác sĩ",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                MedCarePrimaryButton(
                    text = "Thêm thuốc mới vào đơn",
                    icon = Icons.Default.Add,
                    onClick = {
                        allergyWarning = null
                        showAddRxDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (showAddRxDialog) {
                    AlertDialog(
                        onDismissRequest = { showAddRxDialog = false },
                        title = { Text("Kê thêm thuốc cho ${patient.fullName}") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = medicineInput,
                                    onValueChange = { value ->
                                        medicineInput = value
                                        val matched = data.allergies.firstOrNull { allergy ->
                                            value.contains(allergy.substance, ignoreCase = true)
                                        }
                                        allergyWarning = matched?.let {
                                            "Cảnh báo: Bệnh nhân dị ứng với ${it.substance}!"
                                        }
                                    },
                                    label = { Text("Tên thuốc") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                allergyWarning?.let { warn ->
                                    Text(
                                        text = warn,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                OutlinedTextField(
                                    value = dosageInput,
                                    onValueChange = { dosageInput = it },
                                    label = { Text("Liều lượng (VD: 500mg/ngày)") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = instructionsInput,
                                    onValueChange = { instructionsInput = it },
                                    label = { Text("Hướng dẫn sử dụng") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    if (repository != null && medicineInput.isNotBlank()) {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                repository.createPrescription(
                                                    requestingAccountId = accountId,
                                                    patientId = patient.id,
                                                    medicine = medicineInput,
                                                    dosage = dosageInput,
                                                    instructions = instructionsInput
                                                )
                                            }
                                            medicineInput = ""
                                            dosageInput = ""
                                            instructionsInput = ""
                                            showAddRxDialog = false
                                            reloadKey++
                                        }
                                    } else {
                                        showAddRxDialog = false
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Lưu đơn")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { showAddRxDialog = false },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Hủy")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorPrescriptionScreenPreview() {
    MedCareTheme {
        DoctorPrescriptionScreen()
    }
}
