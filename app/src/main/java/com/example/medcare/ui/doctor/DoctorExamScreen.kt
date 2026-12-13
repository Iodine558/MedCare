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
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Allergy
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.Encounter
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.QueueEntry
import com.example.medcare.data.Prescription
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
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

data class DoctorExamData(
    val patient: Patient,
    val allergies: List<Allergy>,
    val encounters: List<Encounter>,
    val orders: List<LabOrderWithResult>,
    val prescriptions: List<Prescription>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorExamScreen(
    accountId: Long = -1L,
    selectedPatientId: Long? = null,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onNavigateToPrescription: (Long) -> Unit = {}
) {
    var selectedTab by remember(accountId) { mutableIntStateOf(0) } // 0: Lịch sử khám, 1: CLS, 2: Đơn thuốc
    var uiState by remember(accountId, selectedPatientId) { mutableStateOf<UiState<DoctorExamData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showAddNoteDialog by remember(accountId) { mutableStateOf(false) }
    var diagnosisInput by remember(accountId) { mutableStateOf("") }
    var notesInput by remember(accountId) { mutableStateOf("") }
    var symptomsInput by remember(accountId) { mutableStateOf("") }
    var vitalSignsInput by remember(accountId) { mutableStateOf("") }
    var queueEntries by remember(accountId) { mutableStateOf<List<QueueEntry>>(emptyList()) }
    var queueError by remember(accountId) { mutableStateOf<String?>(null) }
    var queueActionMessage by remember(accountId) { mutableStateOf<String?>(null) }
    var queueReloadKey by remember(accountId) { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(accountId, queueReloadKey) {
        queueError = null
        try {
            queueEntries = withContext(Dispatchers.IO) {
                BookingCheckInRepository(context).getClinicQueueForStaff(accountId)
            }
        } catch (exception: Exception) {
            queueError = exception.message ?: "Không thể tải hàng đợi khám."
        }
    }

    LaunchedEffect(accountId, selectedPatientId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(
                DoctorExamData(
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
                    encounters = listOf(Encounter(1L, "ENC-DEMO-001", 1L, 1L, 1L, "2026-12-08T09:15:00", "Theo dõi sức khỏe", "Bệnh nhân mẫu")),
                    orders = emptyList(),
                    prescriptions = emptyList()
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
                        message = "Vui lòng chọn bệnh nhân từ danh sách Hồ sơ BN để bắt đầu khám."
                    )
                } else {
                    UiState.Success(
                        DoctorExamData(
                            patient = patient,
                            allergies = repository.getAllergiesForPatient(patient.id, accountId),
                            encounters = repository.getEncountersForPatient(patient.id, accountId),
                            orders = repository.getLabOrdersWithResultsForPatient(patient.id, accountId),
                            prescriptions = repository.getPrescriptionsForPatient(patient.id, accountId)
                        )
                    )
                }
            }.getOrElse { exception ->
                UiState.Error(
                    title = "Không thể tải dữ liệu khám",
                    message = exception.message?.takeIf { it.isNotBlank() }
                        ?: "Vui lòng thử lại sau."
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
            roleSubtitle = "Khám Bệnh",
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
                        Text(
                            text = "Hàng đợi khám",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(
                            onClick = { queueReloadKey++ },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Làm mới hàng đợi")
                        }
                    }
                    queueError?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    queueActionMessage?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (queueEntries.isEmpty() && queueError == null) {
                        Text(
                            text = "Chưa có bệnh nhân trong hàng đợi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        queueEntries.take(5).forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${entry.queueNumber} • ${entry.patientName}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${entry.appointmentCode} • ${entry.timeRange} • ${entry.roomName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = entry.status.replace('_', ' '),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                val nextStatus = if (entry.status == "DANG_KHAM") "HOAN_THANH" else "DANG_KHAM"
                                TextButton(
                                    enabled = accountId > 0L,
                                    onClick = {
                                        scope.launch {
                                            queueActionMessage = null
                                            try {
                                                val result = withContext(Dispatchers.IO) {
                                                    BookingCheckInRepository(context).advanceQueueStatus(
                                                        requestingAccountId = accountId,
                                                        appointmentId = entry.appointmentId,
                                                        nextStatus = nextStatus
                                                    )
                                                }
                                                when (result) {
                                                    is BookingActionResult.Success -> {
                                                        queueActionMessage = result.message
                                                        queueReloadKey++
                                                    }
                                                    is BookingActionResult.Error -> {
                                                        queueActionMessage = result.message
                                                    }
                                                }
                                            } catch (exception: Exception) {
                                                queueActionMessage = exception.message
                                                    ?: "Không thể cập nhật hàng đợi."
                                            }
                                        }
                                    }
                                ) {
                                    Text(if (entry.status == "DANG_KHAM") "Hoàn tất" else "Gọi khám")
                                }
                            }
                        }
                    }
                }
            }

            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải bệnh án điện tử...",
                onRetry = { reloadKey++ }
            ) { data ->
                val patient = data.patient

                if (data.allergies.isNotEmpty()) {
                    MedCareAlertBanner(
                        icon = Icons.Default.Warning,
                        title = "CẢNH BÁO DỊ ỨNG ĐÃ GHI NHẬN",
                        message = data.allergies.joinToString("; ") {
                            "${it.substance} — ${it.reaction ?: "Dị ứng"} (${it.severity})"
                        }
                    )
                }

                // Patient Master Card
                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = patient.fullName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${patient.medicalRecordCode} • ${patient.gender ?: "-"} • ${patient.dateOfBirth ?: "-"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Surface(
                            color = MaterialTheme.medCareColors.surfaceSubtle,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Huyết áp", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("125/80 mmHg", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Column {
                                    Text("Nhịp tim", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("76 bpm", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Column {
                                    Text("SpO2", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("98%", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.medCareColors.success)
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareFilterChip(
                        title = "Lịch sử khám",
                        count = data.encounters.size,
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 }
                    )
                    MedCareFilterChip(
                        title = "Dịch vụ CLS",
                        count = data.orders.size,
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 }
                    )
                    MedCareFilterChip(
                        title = "Đơn thuốc",
                        count = data.prescriptions.size,
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 }
                    )
                }

                when (selectedTab) {
                    0 -> {
                        MedCareSectionHeader(title = "Lịch sử khám bệnh")
                        if (data.encounters.isEmpty()) {
                            MedCareEmptyState(
                                title = "Chưa có đợt khám",
                                message = "Thêm ghi chú đợt khám đầu tiên cho bệnh nhân này."
                            )
                        } else {
                            data.encounters.forEach { enc ->
                                MedCareCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = enc.time.replace("T", " "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            MedCareStatusBadge(
                                                text = if (enc.status == "COMPLETED") "Hoàn tất • ${enc.code}" else "Nháp • ${enc.code}"
                                            )
                                        }
                                        Text(
                                            text = enc.diagnosis ?: "Chưa có chẩn đoán",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (!enc.symptoms.isNullOrBlank()) {
                                            Text(
                                                text = "Triệu chứng: ${enc.symptoms}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!enc.vitalSigns.isNullOrBlank()) {
                                            Text(
                                                text = "Dấu hiệu sinh tồn: ${enc.vitalSigns}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!enc.notes.isNullOrBlank()) {
                                            Text(
                                                text = enc.notes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        MedCareSectionHeader(title = "Chỉ định & Kết quả CLS")
                        if (data.orders.isEmpty()) {
                            MedCareEmptyState(
                                title = "Chưa có chỉ định CLS",
                                message = "Chưa có phiếu xét nghiệm hoặc chụp chiếu nào."
                            )
                        } else {
                            data.orders.forEach { ord ->
                                MedCareCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(ord.description, style = MaterialTheme.typography.titleSmall)
                                            MedCareStatusBadge(text = ord.orderStatus)
                                        }
                                        Text(
                                            text = "Kết quả: ${ord.result?.value ?: "Đang chờ"} ${ord.result?.unit ?: ""}".trim(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        MedCareSectionHeader(title = "Đơn thuốc đã kê")
                        if (data.prescriptions.isEmpty()) {
                            MedCareEmptyState(
                                title = "Chưa có đơn thuốc",
                                message = "Nhấn 'Kê đơn thuốc' bên dưới để tạo đơn thuốc mới."
                            )
                        } else {
                            data.prescriptions.forEach { rx ->
                                MedCareCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${rx.medicine} (${rx.dosage ?: "-"})",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = rx.instructions ?: "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Actions
                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Thao tác lâm sàng",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        MedCareTonalButton(
                            text = "+ Cập nhật ghi chú & chẩn đoán",
                            icon = Icons.Default.EditNote,
                            onClick = { showAddNoteDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                        MedCarePrimaryButton(
                            text = "Kê đơn thuốc cho bệnh nhân",
                            icon = Icons.AutoMirrored.Filled.ReceiptLong,
                            onClick = { onNavigateToPrescription(patient.id) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (showAddNoteDialog) {
                    AlertDialog(
                        onDismissRequest = { showAddNoteDialog = false },
                        title = { Text("Thêm chẩn đoán đợt khám") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = symptomsInput,
                                    onValueChange = { symptomsInput = it },
                                    label = { Text("Triệu chứng") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = vitalSignsInput,
                                    onValueChange = { vitalSignsInput = it },
                                    label = { Text("Dấu hiệu sinh tồn") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = diagnosisInput,
                                    onValueChange = { diagnosisInput = it },
                                    label = { Text("Chẩn đoán") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = notesInput,
                                    onValueChange = { notesInput = it },
                                    label = { Text("Ghi chú lâm sàng") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    if (repository != null && diagnosisInput.isNotBlank()) {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                repository.addEncounterNote(
                                                    accountId,
                                                    patient.id,
                                                    diagnosisInput,
                                                    notesInput,
                                                    symptomsInput,
                                                    vitalSignsInput,
                                                    "COMPLETED"
                                                )
                                            }
                                            diagnosisInput = ""
                                            notesInput = ""
                                            symptomsInput = ""
                                            vitalSignsInput = ""
                                            showAddNoteDialog = false
                                            reloadKey++
                                        }
                                    } else {
                                        showAddNoteDialog = false
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Lưu")
                            }
                        },
                        dismissButton = {
                            Column(horizontalAlignment = Alignment.End) {
                                TextButton(
                                    onClick = {
                                        if (repository != null) {
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    repository.addEncounterNote(
                                                        accountId,
                                                        patient.id,
                                                        diagnosisInput,
                                                        notesInput,
                                                        symptomsInput,
                                                        vitalSignsInput,
                                                        "DRAFT"
                                                    )
                                                }
                                                diagnosisInput = ""
                                                notesInput = ""
                                                symptomsInput = ""
                                                vitalSignsInput = ""
                                                showAddNoteDialog = false
                                                reloadKey++
                                            }
                                        }
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Lưu nháp")
                                }
                                TextButton(
                                    onClick = { showAddNoteDialog = false },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Hủy")
                                }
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
fun DoctorExamScreenPreview() {
    MedCareTheme {
        DoctorExamScreen()
    }
}
