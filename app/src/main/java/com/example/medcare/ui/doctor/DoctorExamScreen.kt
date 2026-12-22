package com.example.medcare.ui.doctor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Allergy
import com.example.medcare.data.AllergyOperationResult
import com.example.medcare.data.AllergyStatus
import com.example.medcare.data.PatientAllergy
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.Encounter
import com.example.medcare.data.EncounterType
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.LabResultOperationResult
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.QueueEntry
import com.example.medcare.data.Prescription
import com.example.medcare.data.Vitals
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DoctorExamData(
    val patient: Patient,
    val allergies: List<PatientAllergy>,
    val encounters: List<Encounter>,
    val orders: List<LabOrderWithResult>,
    val prescriptions: List<Prescription>
)

internal data class DoctorVitalsForm(
    val bpSystolic: String = "",
    val bpDiastolic: String = "",
    val bloodGlucose: String = "",
    val pulse: String = "",
    val temperature: String = "",
    val spo2: String = "",
    val weight: String = "",
    val height: String = ""
) {
    companion object {
        fun from(vitals: Vitals?) = DoctorVitalsForm(
            bpSystolic = vitals?.bpSystolic?.toString().orEmpty(),
            bpDiastolic = vitals?.bpDiastolic?.toString().orEmpty(),
            bloodGlucose = vitals?.bloodGlucose.toInputString(),
            pulse = vitals?.pulse?.toString().orEmpty(),
            temperature = vitals?.temperature.toInputString(),
            spo2 = vitals?.spo2?.toString().orEmpty(),
            weight = vitals?.weight.toInputString(),
            height = vitals?.height.toInputString()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorExamScreen(
    accountId: Long = -1L,
    selectedPatientId: Long? = null,
    repository: MedCareRepository? = null,
    notificationCount: Int = 0,
    onProfileClick: () -> Unit = {},
    onNotificationClick: (() -> Unit)? = null,
    onNavigateToPrescription: (Long) -> Unit = {},
    onOpenPatientExam: (Long) -> Unit = {},
    onBackToQueue: () -> Unit = {}
) {
    var selectedTab by remember(accountId) { mutableIntStateOf(0) } // 0: Lịch sử khám, 1: CLS, 2: Đơn thuốc
    var uiState by remember(accountId, selectedPatientId) { mutableStateOf<UiState<DoctorExamData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showAddNoteDialog by remember(accountId) { mutableStateOf(false) }
    var diagnosisInput by remember(accountId) { mutableStateOf("") }
    var notesInput by remember(accountId) { mutableStateOf("") }
    var symptomsInput by remember(accountId) { mutableStateOf("") }
    var selectedEncounterType by remember(accountId) {
        mutableStateOf(EncounterType.OUTPATIENT)
    }
    var showVitalsDialog by remember(accountId, selectedPatientId) { mutableStateOf(false) }
    var vitalsForm by remember(accountId, selectedPatientId) { mutableStateOf(DoctorVitalsForm()) }
    var vitalsError by remember(accountId, selectedPatientId) { mutableStateOf<String?>(null) }
    var isSavingVitals by remember(accountId, selectedPatientId) { mutableStateOf(false) }
    var vitalsMessage by remember(accountId, selectedPatientId) { mutableStateOf<String?>(null) }
    var queueEntries by remember(accountId) { mutableStateOf<List<QueueEntry>>(emptyList()) }
    var queueError by remember(accountId) { mutableStateOf<String?>(null) }
    var queueActionMessage by remember(accountId) { mutableStateOf<String?>(null) }
    var queueReloadKey by remember(accountId) { mutableIntStateOf(0) }
    var queueLoading by remember(accountId) { mutableStateOf(false) }
    var selectedQueueFilter by remember(accountId) { mutableIntStateOf(0) }
    var activeAppointmentId by remember(accountId) { mutableStateOf<Long?>(null) }
    var reviewAllergy by remember(accountId) { mutableStateOf<PatientAllergy?>(null) }
    var reviewReaction by remember(accountId) { mutableStateOf("") }
    var reviewSeverity by remember(accountId) { mutableStateOf("Nang") }
    var reviewError by remember(accountId) { mutableStateOf<String?>(null) }
    var isConfirmingAllergy by remember(accountId) { mutableStateOf(false) }
    var showLabOrderDialog by remember(accountId, selectedPatientId) { mutableStateOf(false) }
    var selectedLabTests by remember(accountId, selectedPatientId) {
        mutableStateOf<Set<String>>(emptySet())
    }
    var labOtherInput by remember(accountId, selectedPatientId) { mutableStateOf("") }
    var labOrderError by remember(accountId, selectedPatientId) { mutableStateOf<String?>(null) }
    var labOrderSaving by remember(accountId, selectedPatientId) { mutableStateOf(false) }
    var labResultOrder by remember(accountId, selectedPatientId) { mutableStateOf<LabOrderWithResult?>(null) }
    var labResultValue by remember(accountId, selectedPatientId) { mutableStateOf("") }
    var labResultUnit by remember(accountId, selectedPatientId) { mutableStateOf("") }
    var labResultReference by remember(accountId, selectedPatientId) { mutableStateOf("") }
    var labResultError by remember(accountId, selectedPatientId) { mutableStateOf<String?>(null) }
    var labResultSaving by remember(accountId, selectedPatientId) { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(accountId, repository, queueReloadKey) {
        while (isActive) {
            queueLoading = true
            try {
                queueEntries = withContext(Dispatchers.IO) {
                    BookingCheckInRepository(
                        context,
                        appointmentRepository = repository
                    ).getClinicQueueForStaff(accountId)
                }
                queueError = null
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (exception: Exception) {
                queueError = exception.message ?: "Không thể tải hàng đợi khám."
            } finally {
                queueLoading = false
            }
            if (repository == null || accountId < 0L) break
            delay(3_000)
        }
    }

    LaunchedEffect(accountId, selectedPatientId, reloadKey) {
        if (selectedPatientId == null) {
            uiState = UiState.Empty(
                title = "Chọn lượt khám",
                message = "Chọn bệnh nhân trong hàng đợi để xem phiếu khám."
            )
            return@LaunchedEffect
        }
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
                    allergies = listOf(
                        PatientAllergy(
                            id = 1L,
                            patientId = 1L,
                            substance = "Penicillin",
                            reaction = "Phát ban",
                            severity = "Cao",
                            status = AllergyStatus.DA_XAC_NHAN_DI_UNG
                        )
                    ),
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
                val patient = repository.getPatientForRequest(accountId, selectedPatientId)
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa chọn bệnh nhân",
                        message = "Vui lòng chọn bệnh nhân từ danh sách Hồ sơ BN để bắt đầu khám."
                    )
                } else {
                    UiState.Success(
                        DoctorExamData(
                            patient = patient,
                            allergies = repository.getPatientAllergies(patient.id, accountId),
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
            notificationCount = notificationCount,
            notificationContentDescription = "Thông báo",
            onNotificationClick = { onNotificationClick?.invoke() },
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (selectedPatientId == null) {
                DoctorQueueCard(
                    accountId = accountId,
                    entries = queueEntries,
                    isLoading = queueLoading,
                    errorMessage = queueError,
                    actionMessage = queueActionMessage,
                    selectedFilter = selectedQueueFilter,
                    onFilterChange = { selectedQueueFilter = it },
                    onRefresh = { queueReloadKey++ },
                    onOpenPatientExam = { patientId, appointmentId ->
                        activeAppointmentId = appointmentId
                        onOpenPatientExam(patientId)
                    },
                    onAdvance = { entry, nextStatus ->
                        scope.launch {
                            queueActionMessage = null
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    BookingCheckInRepository(
                                        context,
                                        appointmentRepository = repository
                                    ).advanceQueueStatus(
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
                )
            } else {
                MedCareTonalButton(
                    text = "Quay lại hàng đợi khám",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onBackToQueue,
                    modifier = Modifier.fillMaxWidth()
                )
                MedCareStateContent(
                    state = uiState,
                    loadingMessage = "Đang tải bệnh án điện tử...",
                    onRetry = { reloadKey++ }
                ) { data ->
                val patient = data.patient
                val latestVitalsEncounter = data.encounters.firstOrNull { it.vitals != null }
                val encounterToUpdate = data.encounters.firstOrNull {
                    it.appointmentId == activeAppointmentId && it.status != "COMPLETED"
                } ?: data.encounters.firstOrNull { it.status == "DRAFT" }

                val confirmedAllergies = data.allergies.filter {
                    it.id != 0L && it.status == AllergyStatus.DA_XAC_NHAN_DI_UNG
                }
                val pendingAllergies = data.allergies.filter {
                    it.id != 0L && it.status == AllergyStatus.CHUA_RO_TIEN_SU
                }

                if (confirmedAllergies.isNotEmpty()) {
                    MedCareAlertBanner(
                        icon = Icons.Default.Warning,
                        title = "CẢNH BÁO DỊ ỨNG ĐÃ GHI NHẬN",
                        message = confirmedAllergies.joinToString("; ") {
                            "${it.substance} — ${it.reaction ?: "Dị ứng"} (${it.severity})"
                        }
                    )
                }

                pendingAllergies.forEach { allergy ->
                    MedCareCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "KHAI BÁO DỊ ỨNG CHỜ XÁC NHẬN",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "${allergy.substance}${allergy.reaction?.let { " — $it" } ?: ""}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Nguồn: ${allergy.source ?: "Bệnh nhân khai báo"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            MedCareTonalButton(
                                text = "Xác nhận dị ứng",
                                onClick = {
                                    reviewAllergy = allergy
                                    reviewReaction = allergy.reaction.orEmpty()
                                    reviewSeverity = "Nang"
                                    reviewError = null
                                }
                            )
                        }
                    }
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

                    }
                }

                vitalsMessage?.let { message ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                DoctorVitalsCard(
                    vitals = latestVitalsEncounter?.vitals,
                    recordedAt = latestVitalsEncounter?.time,
                    onEdit = {
                        vitalsForm = DoctorVitalsForm.from(
                            encounterToUpdate?.vitals ?: latestVitalsEncounter?.vitals
                        )
                        vitalsError = null
                        showVitalsDialog = true
                    }
                )

                if (showVitalsDialog) {
                    AlertDialog(
                        onDismissRequest = {
                            if (!isSavingVitals) showVitalsDialog = false
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.MedicalServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = { Text("Cập nhật chỉ số sinh hiệu") },
                        text = {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 480.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Lưu kết quả đo vào bệnh án của ${patient.fullName}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DoctorVitalInput(
                                        value = vitalsForm.bpSystolic,
                                        label = "HA tâm thu",
                                        unit = "mmHg",
                                        keyboardType = KeyboardType.Number,
                                        onValueChange = { vitalsForm = vitalsForm.copy(bpSystolic = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DoctorVitalInput(
                                        value = vitalsForm.bpDiastolic,
                                        label = "HA tâm trương",
                                        unit = "mmHg",
                                        keyboardType = KeyboardType.Number,
                                        onValueChange = { vitalsForm = vitalsForm.copy(bpDiastolic = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DoctorVitalInput(
                                        value = vitalsForm.bloodGlucose,
                                        label = "Đường huyết",
                                        unit = "mmol/L",
                                        onValueChange = { vitalsForm = vitalsForm.copy(bloodGlucose = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DoctorVitalInput(
                                        value = vitalsForm.pulse,
                                        label = "Nhịp tim",
                                        unit = "bpm",
                                        keyboardType = KeyboardType.Number,
                                        onValueChange = { vitalsForm = vitalsForm.copy(pulse = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DoctorVitalInput(
                                        value = vitalsForm.temperature,
                                        label = "Nhiệt độ",
                                        unit = "°C",
                                        onValueChange = { vitalsForm = vitalsForm.copy(temperature = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DoctorVitalInput(
                                        value = vitalsForm.spo2,
                                        label = "SpO₂",
                                        unit = "%",
                                        keyboardType = KeyboardType.Number,
                                        onValueChange = { vitalsForm = vitalsForm.copy(spo2 = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DoctorVitalInput(
                                        value = vitalsForm.weight,
                                        label = "Cân nặng",
                                        unit = "kg",
                                        onValueChange = { vitalsForm = vitalsForm.copy(weight = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DoctorVitalInput(
                                        value = vitalsForm.height,
                                        label = "Chiều cao",
                                        unit = "cm",
                                        onValueChange = { vitalsForm = vitalsForm.copy(height = it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                vitalsError?.let { message ->
                                    Text(
                                        text = message,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = !isSavingVitals && repository != null,
                                onClick = {
                                    val (vitals, validationError) = vitalsForm.toVitalsOrError()
                                    if (vitals == null) {
                                        vitalsError = validationError
                                        return@Button
                                    }
                                    scope.launch {
                                        isSavingVitals = true
                                        vitalsError = null
                                        try {
                                            val saved = withContext(Dispatchers.IO) {
                                                repository?.recordEncounterVitals(
                                                    requestingAccountId = accountId,
                                                    patientId = patient.id,
                                                    encounterId = encounterToUpdate?.id,
                                                    vitals = vitals
                                                ) ?: false
                                            }
                                            if (saved) {
                                                showVitalsDialog = false
                                                vitalsMessage = "Đã lưu chỉ số sinh hiệu vào bệnh án."
                                                reloadKey++
                                            } else {
                                                vitalsError = "Không thể lưu sinh hiệu. Vui lòng kiểm tra quyền truy cập và thử lại."
                                            }
                                        } catch (exception: Exception) {
                                            vitalsError = exception.message
                                                ?: "Không thể lưu sinh hiệu. Vui lòng thử lại."
                                        } finally {
                                            isSavingVitals = false
                                        }
                                    }
                                }
                            ) {
                                Text(if (isSavingVitals) "Đang lưu..." else "Lưu sinh hiệu")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !isSavingVitals,
                                onClick = { showVitalsDialog = false }
                            ) {
                                Text("Hủy")
                            }
                        }
                    )
                }

                if (showLabOrderDialog) {
                    val labOptions = listOf(
                        "XET_NGHIEM" to "Công thức máu (CBC)",
                        "XET_NGHIEM" to "Sinh hóa máu",
                        "XET_NGHIEM" to "CRP",
                        "XET_NGHIEM" to "Glucose",
                        "XET_NGHIEM" to "GPO-GOT",
                        "XET_NGHIEM" to "Canxi",
                        "CHAN_DOAN_HINH_ANH" to "Siêu âm",
                        "CHAN_DOAN_HINH_ANH" to "X-quang",
                        "CHAN_DOAN_HINH_ANH" to "ECG"
                    )
                    AlertDialog(
                        onDismissRequest = {
                            if (!labOrderSaving) showLabOrderDialog = false
                        },
                        title = { Text("Chỉ định cận lâm sàng") },
                        text = {
                            Column(
                                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Xét nghiệm", fontWeight = FontWeight.Bold)
                                labOptions.filter { it.first == "XET_NGHIEM" }.forEach { (_, label) ->
                                    val key = "XET_NGHIEM:$label"
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = key in selectedLabTests,
                                            onCheckedChange = { checked ->
                                                selectedLabTests = if (checked) {
                                                    selectedLabTests + key
                                                } else {
                                                    selectedLabTests - key
                                                }
                                            }
                                        )
                                        Text(label)
                                    }
                                }
                                Text("Chẩn đoán hình ảnh", fontWeight = FontWeight.Bold)
                                labOptions.filter { it.first == "CHAN_DOAN_HINH_ANH" }.forEach { (_, label) ->
                                    val key = "CHAN_DOAN_HINH_ANH:$label"
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = key in selectedLabTests,
                                            onCheckedChange = { checked ->
                                                selectedLabTests = if (checked) {
                                                    selectedLabTests + key
                                                } else {
                                                    selectedLabTests - key
                                                }
                                            }
                                        )
                                        Text(label)
                                    }
                                }
                                OutlinedTextField(
                                    value = labOtherInput,
                                    onValueChange = { labOtherInput = it },
                                    label = { Text("Khác") },
                                    placeholder = { Text("Ghi rõ chỉ định khác") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                labOrderError?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !labOrderSaving &&
                                    (selectedLabTests.isNotEmpty() || labOtherInput.isNotBlank()),
                                onClick = {
                                    scope.launch {
                                        labOrderSaving = true
                                        labOrderError = null
                                        val resultCount = withContext(Dispatchers.IO) {
                                            var encounterId = encounterToUpdate?.id
                                                ?: latestVitalsEncounter?.id
                                                ?: data.encounters.firstOrNull()?.id
                                            if (encounterId == null) {
                                                encounterId = repository?.addEncounterNote(
                                                    requestingAccountId = accountId,
                                                    patientId = data.patient.id,
                                                    diagnosis = "Đang khám",
                                                    notes = "",
                                                    symptoms = "",
                                                    encounterType = EncounterType.OUTPATIENT,
                                                    status = "DRAFT"
                                                )?.id
                                            }
                                            if (encounterId == null) return@withContext 0

                                            var created = 0
                                            selectedLabTests.forEach { key ->
                                                val parts = key.split(':', limit = 2)
                                                val orderType = parts.firstOrNull().orEmpty()
                                                val description = parts.getOrNull(1).orEmpty()
                                                val id = repository?.createLabOrder(
                                                    requestingAccountId = accountId,
                                                    patientId = data.patient.id,
                                                    encounterId = encounterId,
                                                    orderType = orderType,
                                                    description = description
                                                )
                                                if (id != null) created++
                                            }
                                            labOtherInput.trim().takeIf { it.isNotEmpty() }?.let { other ->
                                                val id = repository?.createLabOrder(
                                                    requestingAccountId = accountId,
                                                    patientId = data.patient.id,
                                                    encounterId = encounterId,
                                                    orderType = "KHAC",
                                                    description = other
                                                )
                                                if (id != null) created++
                                            }
                                            created
                                        }
                                        labOrderSaving = false
                                        if (resultCount > 0) {
                                            showLabOrderDialog = false
                                            reloadKey++
                                        } else {
                                            labOrderError = "Không thể lưu chỉ định CLS."
                                        }
                                    }
                                }
                            ) {
                                Text(if (labOrderSaving) "Đang lưu..." else "Lưu chỉ định")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !labOrderSaving,
                                onClick = { showLabOrderDialog = false }
                            ) { Text("Hủy") }
                        }
                    )
                }

                labResultOrder?.let { order ->
                    AlertDialog(
                        onDismissRequest = {
                            if (!labResultSaving) labResultOrder = null
                        },
                        title = { Text(if (order.result == null) "Nhập kết quả CLS" else "Cập nhật kết quả CLS") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(order.description, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = labResultValue,
                                    onValueChange = { labResultValue = it },
                                    label = { Text("Kết quả *") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = labResultUnit,
                                    onValueChange = { labResultUnit = it },
                                    label = { Text("Đơn vị") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = labResultReference,
                                    onValueChange = { labResultReference = it },
                                    label = { Text("Khoảng tham chiếu") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                labResultError?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !labResultSaving && labResultValue.isNotBlank(),
                                onClick = {
                                    scope.launch {
                                        labResultSaving = true
                                        labResultError = null
                                        val saveResult = try {
                                            withContext(Dispatchers.IO) {
                                                repository?.saveLabResult(
                                                    requestingAccountId = accountId,
                                                    patientId = data.patient.id,
                                                    orderId = order.orderId,
                                                    value = labResultValue,
                                                    unit = labResultUnit,
                                                    referenceRange = labResultReference
                                                )
                                            }
                                        } catch (exception: Exception) {
                                            LabResultOperationResult.Error(
                                                exception.message ?: "Không thể lưu kết quả CLS"
                                            )
                                        }
                                        labResultSaving = false
                                        when (saveResult) {
                                            is LabResultOperationResult.Success -> {
                                                labResultOrder = null
                                                reloadKey++
                                            }
                                            is LabResultOperationResult.Error -> {
                                                labResultError = saveResult.message
                                            }
                                            null -> {
                                                labResultError = "Kho dữ liệu chưa sẵn sàng."
                                            }
                                        }
                                    }
                                }
                            ) {
                                Text(if (labResultSaving) "Đang lưu..." else "Lưu kết quả")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !labResultSaving,
                                onClick = { labResultOrder = null }
                            ) { Text("Hủy") }
                        }
                    )
                }

                reviewAllergy?.let { allergy ->
                    AlertDialog(
                        onDismissRequest = {
                            if (!isConfirmingAllergy) reviewAllergy = null
                        },
                        title = { Text("Xác nhận dị ứng") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Tác nhân: ${allergy.substance}")
                                OutlinedTextField(
                                    value = reviewReaction,
                                    onValueChange = { reviewReaction = it },
                                    label = { Text("Biểu hiện") },
                                    enabled = !isConfirmingAllergy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = reviewSeverity,
                                    onValueChange = { reviewSeverity = it },
                                    label = { Text("Mức độ") },
                                    placeholder = { Text("Nhẹ / Trung bình / Cao") },
                                    enabled = !isConfirmingAllergy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                reviewError?.let {
                                    Text(
                                        text = it,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !isConfirmingAllergy && repository != null,
                                onClick = {
                                    scope.launch {
                                        isConfirmingAllergy = true
                                        reviewError = null
                                        val result = withContext(Dispatchers.IO) {
                                            repository!!.confirmPatientAllergy(
                                                requestingAccountId = accountId,
                                                allergyId = allergy.id,
                                                reaction = reviewReaction,
                                                severity = reviewSeverity.ifBlank { "Chưa xác định" }
                                            )
                                        }
                                        isConfirmingAllergy = false
                                        when (result) {
                                            is AllergyOperationResult.Success -> {
                                                reviewAllergy = null
                                                reloadKey++
                                            }
                                            is AllergyOperationResult.Error -> reviewError = result.message
                                        }
                                    }
                                }
                            ) {
                                Text(if (isConfirmingAllergy) "Đang xác nhận..." else "Xác nhận")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !isConfirmingAllergy,
                                onClick = { reviewAllergy = null }
                            ) {
                                Text("Hủy")
                            }
                        }
                    )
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
                        MedCarePrimaryButton(
                            text = "Thêm chỉ định cận lâm sàng",
                            icon = Icons.Default.MedicalServices,
                            onClick = {
                                selectedLabTests = emptySet()
                                labOtherInput = ""
                                labOrderError = null
                                showLabOrderDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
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
                                        ord.result?.referenceRange?.takeIf { it.isNotBlank() }?.let { range ->
                                            Text(
                                                text = "Khoảng tham chiếu: $range",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                        MedCareTonalButton(
                                            text = if (ord.result == null) "Nhập kết quả" else "Cập nhật kết quả",
                                            icon = Icons.Default.EditNote,
                                            onClick = {
                                                labResultOrder = ord
                                                labResultValue = ord.result?.value.orEmpty()
                                                labResultUnit = ord.result?.unit.orEmpty()
                                                labResultReference = ord.result?.referenceRange.orEmpty()
                                                labResultError = null
                                            }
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
                            text = "Thao tác lâm sàng & Hàng đợi",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MedCareTonalButton(
                                text = "Gọi BN tiếp theo",
                                icon = Icons.Default.Person,
                                onClick = {
                                    scope.launch {
                                        val appointmentId = activeAppointmentId
                                        val result = withContext(Dispatchers.IO) {
                                            if (appointmentId == null) {
                                                BookingActionResult.Error(
                                                    "Không xác định được lịch khám đang được chọn."
                                                )
                                            } else {
                                                BookingCheckInRepository(
                                                    context,
                                                    appointmentRepository = repository
                                                ).advanceQueueStatus(
                                                    requestingAccountId = accountId,
                                                    appointmentId = appointmentId,
                                                    nextStatus = "DANG_KHAM"
                                                )
                                            }
                                        }
                                        queueActionMessage = when (result) {
                                            is BookingActionResult.Success ->
                                                "Đã chuyển bệnh nhân sang trạng thái đang khám."
                                            is BookingActionResult.Error -> result.message
                                        }
                                        queueReloadKey++
                                        reloadKey++
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            queueActionMessage?.let { message ->
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            MedCareTonalButton(
                                text = "Hoàn thành khám",
                                icon = Icons.Default.EditNote,
                                onClick = {
                                    scope.launch {
                                        val appointmentId = activeAppointmentId
                                        val result = withContext(Dispatchers.IO) {
                                            if (appointmentId == null) {
                                                BookingActionResult.Error(
                                                    "Không xác định được lịch khám đang được chọn."
                                                )
                                            } else {
                                                BookingCheckInRepository(
                                                    context,
                                                    appointmentRepository = repository
                                                ).advanceQueueStatus(
                                                    requestingAccountId = accountId,
                                                    appointmentId = appointmentId,
                                                    nextStatus = "HOAN_THANH"
                                                )
                                            }
                                        }
                                        queueActionMessage = when (result) {
                                            is BookingActionResult.Success ->
                                                "Đã hoàn thành lịch khám."
                                            is BookingActionResult.Error -> result.message
                                        }
                                        queueReloadKey++
                                        reloadKey++
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        MedCareTonalButton(
                            text = "+ Cập nhật ghi chú & chẩn đoán đợt khám",
                            icon = Icons.Default.EditNote,
                            onClick = {
                                selectedEncounterType = EncounterType.OUTPATIENT
                                showAddNoteDialog = true
                            },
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
                                Text("Loại hình khám")
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    EncounterType.entries.forEach { encounterType ->
                                        FilterChip(
                                            selected = selectedEncounterType == encounterType,
                                            onClick = { selectedEncounterType = encounterType },
                                            label = { Text(encounterType.label) }
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = symptomsInput,
                                    onValueChange = { symptomsInput = it },
                                    label = { Text("Triệu chứng") },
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
                                            val savedDiagnosis = diagnosisInput
                                            withContext(Dispatchers.IO) {
                                                repository.addEncounterNote(
                                                    requestingAccountId = accountId,
                                                    patientId = patient.id,
                                                    diagnosis = savedDiagnosis,
                                                    notes = notesInput,
                                                    symptoms = symptomsInput,
                                                    encounterType = selectedEncounterType,
                                                    status = "COMPLETED"
                                                )
                                            }
                                            com.example.medcare.data.NotificationHelper.sendSystemNotification(
                                                context,
                                                "Kết quả khám bệnh mới",
                                                "BS. Lê Thu Hà đã cập nhật chẩn đoán: $savedDiagnosis. Mở app để xem chi tiết đơn thuốc & dặn dò."
                                            )
                                            diagnosisInput = ""
                                            notesInput = ""
                                            symptomsInput = ""
                                            selectedEncounterType = EncounterType.OUTPATIENT
                                            showAddNoteDialog = false
                                            reloadKey++
                                        }
                                    } else {
                                        showAddNoteDialog = false
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Lưu & Gửi thông báo")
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
                                                        requestingAccountId = accountId,
                                                        patientId = patient.id,
                                                        diagnosis = diagnosisInput,
                                                        notes = notesInput,
                                                        symptoms = symptomsInput,
                                                        encounterType = selectedEncounterType,
                                                        status = "DRAFT"
                                                    )
                                                }
                                                diagnosisInput = ""
                                                notesInput = ""
                                                symptomsInput = ""
                                                selectedEncounterType = EncounterType.OUTPATIENT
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
}

@Composable
private fun DoctorVitalsCard(
    vitals: Vitals?,
    recordedAt: String?,
    onEdit: () -> Unit
) {
    MedCareCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.MedicalServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Chỉ số sinh hiệu",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = recordedAt?.takeIf(String::isNotBlank)
                                ?.replace("T", " ")
                                ?.take(16)
                                ?.let { "Ghi nhận gần nhất · $it" }
                                ?: "Chưa có dữ liệu đo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EditNote,
                        contentDescription = "Cập nhật chỉ số sinh hiệu"
                    )
                    Text("Sửa")
                }
            }

            val bloodPressure = when {
                vitals?.bpSystolic != null && vitals.bpDiastolic != null ->
                    "${vitals.bpSystolic}/${vitals.bpDiastolic}"
                vitals?.bpSystolic != null -> "${vitals.bpSystolic}/—"
                vitals?.bpDiastolic != null -> "—/${vitals.bpDiastolic}"
                else -> null
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DoctorVitalTile("Huyết áp", bloodPressure ?: "—", "mmHg", Modifier.weight(1f))
                DoctorVitalTile("Đường huyết", vitals?.bloodGlucose.displayVital(), "mmol/L", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DoctorVitalTile("Nhịp tim", vitals?.pulse?.toString() ?: "—", "bpm", Modifier.weight(1f))
                DoctorVitalTile("Nhiệt độ", vitals?.temperature.displayVital(), "°C", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DoctorVitalTile("SpO₂", vitals?.spo2?.toString() ?: "—", "%", Modifier.weight(1f))
                DoctorVitalTile("Cân nặng", vitals?.weight.displayVital(), "kg", Modifier.weight(1f))
            }
            DoctorVitalTile("Chiều cao", vitals?.height.displayVital(), "cm", Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DoctorVitalTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (value != "—") {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DoctorVitalInput(
    value: String,
    label: String,
    unit: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Decimal,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        suffix = { Text(unit) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier
    )
}

internal fun DoctorVitalsForm.toVitalsOrError(): Pair<Vitals?, String?> {
    val systolic = bpSystolic.takeIf(String::isNotBlank)?.toIntOrNull()
    val diastolic = bpDiastolic.takeIf(String::isNotBlank)?.toIntOrNull()
    val pulseValue = pulse.takeIf(String::isNotBlank)?.toIntOrNull()
    val spo2Value = spo2.takeIf(String::isNotBlank)?.toIntOrNull()
    val temperatureValue = temperature.toDecimalOrNull()
    val glucoseValue = bloodGlucose.toDecimalOrNull()
    val weightValue = weight.toDecimalOrNull()
    val heightValue = height.toDecimalOrNull()

    val invalidNumber = listOf(
        bpSystolic to systolic,
        bpDiastolic to diastolic,
        pulse to pulseValue,
        spo2 to spo2Value
    ).any { (input, value) -> input.isNotBlank() && value == null } || listOf(
        bloodGlucose to glucoseValue,
        temperature to temperatureValue,
        weight to weightValue,
        height to heightValue
    ).any { (input, value) -> input.isNotBlank() && value == null }
    if (invalidNumber) return null to "Nhập giá trị số hợp lệ cho từng chỉ số."
    if ((systolic == null) != (diastolic == null)) {
        return null to "Nhập đủ cả huyết áp tâm thu và tâm trương."
    }
    if (systolic != null &&
        (systolic !in 40..300 || diastolic == null || diastolic !in 20..200 || systolic <= diastolic)
    ) {
        return null to "Kiểm tra lại giá trị huyết áp."
    }
    if (pulseValue != null && pulseValue !in 20..250) return null to "Nhịp tim phải từ 20 đến 250 bpm."
    if (spo2Value != null && spo2Value !in 50..100) return null to "SpO₂ phải từ 50 đến 100%."
    if (temperatureValue != null && temperatureValue !in 25.0..45.0) return null to "Nhiệt độ phải từ 25 đến 45 °C."
    if (glucoseValue != null && glucoseValue !in 1.0..50.0) return null to "Đường huyết phải từ 1 đến 50 mmol/L."
    if (weightValue != null && weightValue !in 0.2..500.0) return null to "Cân nặng phải từ 0,2 đến 500 kg."
    if (heightValue != null && heightValue !in 20.0..250.0) return null to "Chiều cao phải từ 20 đến 250 cm."
    if (listOf(systolic, diastolic, pulseValue, spo2Value, temperatureValue, glucoseValue, weightValue, heightValue)
            .all { it == null }
    ) {
        return null to "Nhập ít nhất một chỉ số sinh hiệu."
    }

    return Vitals(
        bpSystolic = systolic,
        bpDiastolic = diastolic,
        pulse = pulseValue,
        temperature = temperatureValue,
        bloodGlucose = glucoseValue,
        weight = weightValue,
        height = heightValue,
        spo2 = spo2Value
    ) to null
}

private fun String.toDecimalOrNull(): Double? =
    trim().replace(',', '.').takeIf(String::isNotEmpty)?.toDoubleOrNull()

private fun Double?.toInputString(): String =
    this?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty()

private fun Double?.displayVital(): String = toInputString().ifBlank { "—" }

@Composable
private fun DoctorQueueCard(
    accountId: Long,
    entries: List<QueueEntry>,
    isLoading: Boolean,
    errorMessage: String?,
    actionMessage: String?,
    selectedFilter: Int,
    onFilterChange: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenPatientExam: (Long, Long) -> Unit,
    onAdvance: (QueueEntry, String) -> Unit
) {
    val waitingCount = entries.count {
        it.status == "CHO_CHECK_IN" || it.status == "DANG_CHO_KHAM"
    }
    val inProgressCount = entries.count { it.status == "DANG_KHAM" }
    val filteredEntries = when (selectedFilter) {
        1 -> entries.filter { it.status == "CHO_CHECK_IN" || it.status == "DANG_CHO_KHAM" }
        2 -> entries.filter { it.status == "DANG_KHAM" }
        else -> entries
    }

    MedCareCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Hàng đợi khám",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${entries.size} bệnh nhân đang trong danh sách",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Làm mới hàng đợi khám"
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QueueSummaryCard(
                    modifier = Modifier.weight(1f),
                    value = waitingCount,
                    label = "Đang chờ"
                )
                QueueSummaryCard(
                    modifier = Modifier.weight(1f),
                    value = inProgressCount,
                    label = "Đang khám"
                )
                QueueSummaryCard(
                    modifier = Modifier.weight(1f),
                    value = entries.size,
                    label = "Tổng lượt"
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MedCareFilterChip(
                    title = "Tất cả",
                    selected = selectedFilter == 0,
                    count = entries.size,
                    onClick = { onFilterChange(0) }
                )
                MedCareFilterChip(
                    title = "Đang chờ",
                    selected = selectedFilter == 1,
                    count = waitingCount,
                    onClick = { onFilterChange(1) }
                )
                MedCareFilterChip(
                    title = "Đang khám",
                    selected = selectedFilter == 2,
                    count = inProgressCount,
                    onClick = { onFilterChange(2) }
                )
            }

            errorMessage?.let {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            actionMessage?.let {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            if (isLoading && entries.isEmpty()) {
                Text(
                    text = "Đang tải hàng đợi...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                )
            } else if (filteredEntries.isEmpty()) {
                Text(
                    text = if (entries.isEmpty()) {
                        "Chưa có bệnh nhân trong hàng đợi."
                    } else {
                        "Không có bệnh nhân ở trạng thái này."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                )
            } else {
                filteredEntries.forEachIndexed { index, entry ->
                    QueuePatientCard(
                        entry = entry,
                        accountId = accountId,
                        onOpenPatientExam = onOpenPatientExam,
                        onAdvance = onAdvance
                    )
                    if (index != filteredEntries.lastIndex) {
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueSummaryCard(
    modifier: Modifier,
    value: Int,
    label: String
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueuePatientCard(
    entry: QueueEntry,
    accountId: Long,
    onOpenPatientExam: (Long, Long) -> Unit = { _, _ -> },
    onAdvance: (QueueEntry, String) -> Unit
) {
    val isInProgress = entry.status == "DANG_KHAM"
    val containerColor = if (isInProgress) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val cardBorder = BorderStroke(
        width = 1.dp,
        color = if (isInProgress) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        }
    )
    val badgeContainerColor = when (entry.status) {
        "DANG_KHAM" -> MaterialTheme.colorScheme.primary
        "DANG_CHO_KHAM" -> MaterialTheme.colorScheme.secondaryContainer
        "CHO_CHECK_IN" -> MaterialTheme.medCareColors.warningContainer
        "HOAN_THANH" -> MaterialTheme.medCareColors.successContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeContentColor = when (entry.status) {
        "DANG_KHAM" -> MaterialTheme.colorScheme.onPrimary
        "DANG_CHO_KHAM" -> MaterialTheme.colorScheme.onSecondaryContainer
        "CHO_CHECK_IN" -> MaterialTheme.medCareColors.onWarningContainer
        "HOAN_THANH" -> MaterialTheme.medCareColors.onSuccessContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val (actionLabel, nextStatus) = when (entry.status) {
        "CHO_CHECK_IN" -> "Check-in" to "DA_CHECK_IN"
        "DANG_CHO_KHAM" -> "Gọi khám" to "DANG_KHAM"
        "DANG_KHAM" -> "Hoàn tất" to "HOAN_THANH"
        else -> null to null
    }
    val formattedTime = remember(entry.timeRange) { formatQueueTimeDisplay(entry.timeRange) }
    val primaryTextColor = if (isInProgress) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryTextColor = if (isInProgress) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    MedCareCard(
        modifier = Modifier.semantics {
            contentDescription = "Mở phiếu khám của ${entry.patientName}"
        },
        containerColor = containerColor,
        border = cardBorder,
        onClick = { onOpenPatientExam(entry.patientId, entry.appointmentId) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (isInProgress) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics {
                            contentDescription = "Số thứ tự ${entry.queueNumber}"
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = entry.queueNumber.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isInProgress) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = entry.patientName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = primaryTextColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        MedCareStatusBadge(
                            text = queueStatusLabel(entry.status),
                            containerColor = badgeContainerColor,
                            contentColor = badgeContentColor
                        )
                        Text(
                            text = entry.appointmentCode,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = if (isInProgress) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryTextColor
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.MedicalServices,
                            contentDescription = null,
                            tint = secondaryTextColor,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = entry.roomName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = primaryTextColor
                            )
                            Text(
                                text = entry.specialty,
                                style = MaterialTheme.typography.bodySmall,
                                color = secondaryTextColor
                            )
                        }
                    }

                    if (actionLabel != null && nextStatus != null) {
                        Button(
                            enabled = accountId > 0L,
                            onClick = { onAdvance(entry, nextStatus) },
                            shape = MaterialTheme.shapes.medium,
                            colors = if (isInProgress) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .semantics {
                                    contentDescription = "$actionLabel cho ${entry.patientName}"
                                }
                        ) {
                            Text(
                                text = actionLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private val ISO_DATE_TIME_REGEX = Regex(
    """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}:\d{2})(?::\d{2})?(?:\.\d+)?(?:Z|[+-]\d{2}:?\d{2})?$"""
)
private val DATE_AND_RANGE_REGEX = Regex("""^(\d{4})-(\d{2})-(\d{2})\s+(.+)$""")

private fun formatQueueTimeDisplay(rawTime: String): String {
    val trimmed = rawTime.trim()
    if (trimmed.isEmpty()) return "Chưa có giờ hẹn"

    ISO_DATE_TIME_REGEX.matchEntire(trimmed)?.let { match ->
        val (year, month, day, time) = match.destructured
        return "$time • $day/$month/$year"
    }

    DATE_AND_RANGE_REGEX.matchEntire(trimmed)?.let { match ->
        val (year, month, day, range) = match.destructured
        return "$range • $day/$month/$year"
    }

    return trimmed
}

private fun queueStatusLabel(status: String): String = when (status) {
    "CHO_CHECK_IN" -> "Chờ check-in"
    "DANG_CHO_KHAM" -> "Đang chờ khám"
    "DANG_KHAM" -> "Đang khám"
    "HOAN_THANH" -> "Hoàn thành"
    else -> status.replace('_', ' ')
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun QueuePatientCardPreview() {
    MedCareTheme {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QueuePatientCard(
                entry = QueueEntry(
                    appointmentId = 2L,
                    patientId = 2L,
                    appointmentCode = "APT-DEMO-002",
                    queueNumber = 101,
                    patientName = "Trần Gia Bảo",
                    medicalRecordCode = "MR-002",
                    specialty = "Nội tổng quát",
                    roomName = "Phòng khám 204",
                    timeRange = "2026-12-09T10:30:00",
                    status = "CHO_CHECK_IN",
                    checkedInAt = null
                ),
                accountId = 1L,
                onAdvance = { _, _ -> }
            )
            QueuePatientCard(
                entry = QueueEntry(
                    appointmentId = 3L,
                    patientId = 3L,
                    appointmentCode = "APT-DEMO-003",
                    queueNumber = 102,
                    patientName = "Nguyễn Hoàng Minh Anh",
                    medicalRecordCode = "MR-003",
                    specialty = "Nội Hô hấp",
                    roomName = "Phòng khám 204",
                    timeRange = "2026-12-09 08:00 - 08:30",
                    status = "DANG_KHAM",
                    checkedInAt = "08:05"
                ),
                accountId = 1L,
                onAdvance = { _, _ -> }
            )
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
