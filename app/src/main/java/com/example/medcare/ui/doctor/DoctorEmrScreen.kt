package com.example.medcare.ui.doctor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import com.example.medcare.data.Appointment
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.MediaVault
import com.example.medcare.ui.components.ImagingPreview
import com.example.medcare.ui.patient.MedicationCourse
import com.example.medcare.ui.patient.PrescriptionHeader
import com.example.medcare.ui.patient.byVisit
import com.example.medcare.data.AllergyStatus
import com.example.medcare.data.ApiException
import com.example.medcare.data.ClinicLabels
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.Encounter
import com.example.medcare.data.EncounterType
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientAllergy
import com.example.medcare.data.PatientOperationResult
import com.example.medcare.data.Prescription
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.state.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DoctorEmrData(
    val patient: Patient,
    val allergies: List<PatientAllergy>,
    val encounters: List<Encounter>,
    val labOrders: List<LabOrderWithResult>,
    val prescriptions: List<Prescription>,
    val followUp: Appointment?
)

@Composable
fun DoctorEmrScreen(
    accountId: Long,
    selectedPatientId: Long?,
    repository: MedCareRepository?,
    onBack: () -> Unit,
    onOpenExam: (Long) -> Unit
) {
    BackHandler(onBack = onBack)

    var uiState by remember(accountId, selectedPatientId) {
        mutableStateOf<UiState<DoctorEmrData>>(UiState.Loading)
    }
    var reloadKey by remember(accountId, selectedPatientId) { mutableIntStateOf(0) }
    var showProfileEdit by remember(accountId, selectedPatientId) { mutableStateOf(false) }
    var showEncounterEdit by remember(accountId, selectedPatientId) { mutableStateOf(false) }
    var isSaving by remember(accountId, selectedPatientId) { mutableStateOf(false) }
    val context = LocalContext.current
    val vault = remember(repository) { MediaVault(context) { repository?.remoteClient } }
    var encounterError by remember(accountId, selectedPatientId) { mutableStateOf<String?>(null) }
    var profileError by remember(accountId, selectedPatientId) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(accountId, selectedPatientId, reloadKey, repository) {
        if (selectedPatientId == null) {
            uiState = UiState.Empty(
                title = "Chưa chọn bệnh nhân",
                message = "Vui lòng quay lại hồ sơ bệnh nhân và chọn một hồ sơ."
            )
            return@LaunchedEffect
        }
        if (repository == null) {
            uiState = UiState.Error(
                title = "Kho dữ liệu chưa sẵn sàng",
                message = "Không thể tải hồ sơ bệnh án."
            )
            return@LaunchedEffect
        }
        if (uiState !is UiState.Success) uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientForRequest(accountId, selectedPatientId)
                    ?: return@runCatching UiState.Empty(
                        title = "Không tìm thấy hồ sơ",
                        message = "Hồ sơ bệnh nhân không tồn tại hoặc bạn không có quyền truy cập."
                    )
                UiState.Success(
                    DoctorEmrData(
                        patient = patient,
                        allergies = repository.getPatientAllergies(patient.id, accountId),
                        encounters = repository.getEncountersForPatient(patient.id, accountId),
                        labOrders = repository.getLabOrdersWithResultsForPatient(patient.id, accountId),
                        prescriptions = repository.getPrescriptionsForPatient(patient.id, accountId),
                        followUp = repository.getAppointmentDetailsForPatient(patient.id, accountId).map { it.appointment }
                            .filter { it.status in AppointmentStatus.active && it.time.take(10) > LocalDate.now().toString() }
                            .minByOrNull { it.time }
                    )
                )
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải hồ sơ bệnh án",
                    message = it.message ?: "Vui lòng thử lại sau."
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại")
            }
            Text(
                text = "Hồ sơ bệnh án",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        HorizontalDivider()

        MedCareStateContent(
            state = uiState,
            loadingMessage = "Đang tải sổ khám bệnh...",
            onRetry = { reloadKey++ }
        ) { data ->
            val patient = data.patient
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "SỔ KHÁM BỆNH",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Mã hồ sơ: ${patient.medicalRecordCode}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        EmrField("Họ tên", patient.fullName)
                        EmrField("Ngày sinh", patient.dateOfBirth?.let(ClinicSchedule::formatDate) ?: "Chưa rõ")
                        EmrField("Giới tính", patient.gender ?: "Chưa rõ")
                        EmrField("CCCD/CMND", patient.identityCard ?: "Chưa có")
                        EmrField("Điện thoại", patient.phone ?: "Chưa có")
                        EmrField("Địa chỉ", patient.address ?: "Chưa có")

                        val confirmed = data.allergies.filter {
                            it.id != 0L && it.status == AllergyStatus.DA_XAC_NHAN_DI_UNG
                        }
                        val declared = data.allergies.filter { it.isPendingDeclaration }
                        if (declared.isNotEmpty()) {
                            EmrField("Dị ứng chờ xác nhận", declared.joinToString("; ") { it.substance })
                        }
                        EmrField(
                            "Dị ứng",
                            if (confirmed.isEmpty()) "Chưa ghi nhận" else confirmed.joinToString("; ") {
                                "${it.substance}${it.reaction?.let { reaction -> " ($reaction)" } ?: ""}"
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    profileError = null
                                    showProfileEdit = true
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null)
                                Text("Sửa hồ sơ")
                            }
                            Button(
                                onClick = { onOpenExam(patient.id) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Text("Cập nhật khám")
                            }
                        }
                    }
                }

                EmrSection(title = "I. Phần ghi nhận lần khám") {
                    if (data.encounters.isEmpty()) {
                        EmrInfo("Chưa có đợt khám nào trong hồ sơ.")
                    } else {
                        data.encounters.sortedByDescending { it.time }.forEach { encounter ->
                            EmrEncounter(encounter)
                        }
                    }
                    TextButton(onClick = { encounterError = null; showEncounterEdit = true }) {
                        Text("+ Thêm ghi chú/đợt khám")
                    }
                }

                EmrSection(title = "II. Chỉ định và xét nghiệm") {
                    if (data.labOrders.isEmpty()) {
                        EmrInfo("Chưa có chỉ định cận lâm sàng.")
                    } else {
                        data.labOrders.forEach { order ->
                            EmrField(
                                order.orderCode,
                                "${order.description}, " + when {
                                    order.orderStatus == "DA_HUY" -> "đã hủy"
                                    order.result != null -> "có kết quả"
                                    else -> "chờ kết quả"
                                }
                            )
                            order.result?.let { result ->
                                EmrField(
                                    result.code,
                                    "${result.value ?: "-"} ${result.unit ?: ""}" +
                                        (result.referenceRange?.let { " (tham chiếu $it)" } ?: "")
                                )
                                result.time?.let { EmrInfo("Trả kết quả lúc ${ClinicSchedule.formatDateTime(it)}") }
                                result.imageRef?.let { ImagingPreview(it, order.description, vault) }
                            }
                        }
                    }
                }

                EmrSection(title = "III. Chẩn đoán và đơn thuốc") {
                    val completedEncounters = data.encounters.filter {
                        it.status == "COMPLETED"
                    }
                    if (completedEncounters.isEmpty()) {
                        EmrInfo("Chưa có chẩn đoán hoàn tất.")
                    } else {
                        completedEncounters.sortedByDescending { it.time }.forEach { encounter ->
                            EmrField(
                                ClinicSchedule.formatDate(encounter.time),
                                encounter.diagnosis ?: "Chưa ghi chẩn đoán"
                            )
                        }
                    }

                    if (data.prescriptions.isEmpty()) {
                        EmrInfo("Chưa có đơn thuốc.")
                    } else {
                        data.prescriptions.byVisit().forEach { visit ->
                            PrescriptionHeader(visit)
                            visit.forEach { MedicationCourse(it) }
                        }
                    }
                }

                EmrSection(title = "IV. Lời dặn và hẹn tái khám") {
                    val advice = data.encounters
                        .sortedByDescending { it.time }
                        .firstOrNull { !it.notes.isNullOrBlank() }
                        ?.notes
                    EmrInfo(advice ?: "Chưa ghi lời dặn.")
                    EmrField("Lịch hẹn tới", data.followUp?.let { ClinicSchedule.formatDateTime(it.time) } ?: "Chưa hẹn")
                }
            }
        }
    }

    if (showProfileEdit) {
        val patient = (uiState as? UiState.Success)?.data?.patient
        if (patient != null) {
            PatientFormDialog(patient, isSaving, profileError, onDismiss = { showProfileEdit = false }) { form ->
                isSaving = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try {
                            repository?.updatePatient(
                                accountId, patient.id, form.name, form.identityCard, form.isoBirthDate, form.gender, form.phone, form.address
                            ) ?: PatientOperationResult.Error("Kho dữ liệu chưa sẵn sàng")
                        } catch (error: ApiException) {
                            PatientOperationResult.Error(error.message ?: "Máy chủ chưa xử lý được yêu cầu.")
                        }
                    }
                    isSaving = false
                    when (result) {
                        is PatientOperationResult.Success -> {
                            showProfileEdit = false
                            reloadKey++
                        }
                        is PatientOperationResult.Error -> profileError = result.message
                    }
                }
            }
        }
    }

    if (showEncounterEdit && selectedPatientId != null) {
        EncounterDialog(
            patientName = (uiState as? UiState.Success)?.data?.patient?.fullName.orEmpty(),
            existing = null,
            visitReason = null,
            isBusy = isSaving,
            error = encounterError,
            onSave = { symptoms, diagnosis, notes, type, complete ->
                isSaving = true
                encounterError = null
                scope.launch {
                    val failure = withContext(Dispatchers.IO) {
                        try {
                            // saveEncounter gửi luôn thông báo cho bệnh nhân.
                            val saved = repository?.saveEncounter(
                                accountId, selectedPatientId, null, null, symptoms, diagnosis, notes, null, complete, type
                            )
                            if (saved == null) "Không thể lưu đợt khám." else null
                        } catch (error: ApiException) {
                            error.message ?: "Không thể lưu đợt khám."
                        }
                    }
                    isSaving = false
                    encounterError = failure
                    if (failure == null) {
                        showEncounterEdit = false
                        reloadKey++
                    }
                }
            },
            onDismiss = { showEncounterEdit = false }
        )
    }
}
@Composable
private fun EmrSection(title: String, content: @Composable () -> Unit) {
    MedCareCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun EmrEncounter(encounter: Encounter) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        EmrField(
            "${ClinicSchedule.formatDate(encounter.time)}, ${encounter.encounterType.label}, ${ClinicLabels.encounter(encounter.status)}",
            encounter.diagnosis ?: "Chưa ghi chẩn đoán"
        )
        encounter.symptoms?.takeIf { it.isNotBlank() }?.let {
            EmrInfo("Triệu chứng: $it")
        }
        encounter.notes?.takeIf { it.isNotBlank() }?.let {
            EmrInfo("Ghi chú: $it")
        }
    }
}

@Composable
private fun EmrField(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun EmrInfo(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium
    )
}

