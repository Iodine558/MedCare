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
import androidx.compose.material.icons.filled.PersonOff
import com.example.medcare.data.MediaVault
import com.example.medcare.data.XrayAdvisor
import com.example.medcare.ui.components.ImagingPreview
import com.example.medcare.ui.components.MedCareFormSection
import com.example.medcare.ui.patient.MedicationCourse
import com.example.medcare.ui.patient.PrescriptionHeader
import com.example.medcare.ui.patient.byVisit
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.Encounter
import com.example.medcare.data.LabOrderWithResult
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
import android.database.SQLException
import android.util.Log
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Science
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.medcare.data.AllergyOperationResult
import com.example.medcare.data.ApiException
import com.example.medcare.data.AppointmentStatus
import com.example.medcare.data.ClinicLabels
import com.example.medcare.data.LabResultOperationResult
import com.example.medcare.data.PatientAllergy
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.LabFlag
import com.example.medcare.data.LabReference
import com.example.medcare.data.VitalLevel
import com.example.medcare.data.VitalSigns
import com.example.medcare.ui.components.ActionNotice
import com.example.medcare.ui.components.AutoRefreshEffect
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareNotice
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DoctorExamData(
    val patient: Patient,
    val allergies: List<Allergy>,
    val declaredAllergies: List<PatientAllergy>,
    val encounters: List<Encounter>,
    val orders: List<LabOrderWithResult>,
    val prescriptions: List<Prescription>,
    val doctorId: Long?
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
    hasUnreadNotifications: Boolean = false,
    onProfileClick: () -> Unit = {},
    onNotificationClick: (() -> Unit)? = null,
    onNavigateToPrescription: (Long) -> Unit = {},
    onOpenPatientExam: (Long) -> Unit = {},
    onBackToQueue: () -> Unit = {}
) {
    var selectedTab by rememberSaveable(accountId) { mutableIntStateOf(0) } // 0: Lịch sử khám, 1: CLS, 2: Đơn thuốc
    var uiState by remember(accountId, selectedPatientId) { mutableStateOf<UiState<DoctorExamData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var openDialog by remember(accountId, selectedPatientId) { mutableStateOf<ExamDialog?>(null) }
    var dialogError by remember(accountId, selectedPatientId) { mutableStateOf<String?>(null) }
    var isBusy by remember(accountId) { mutableStateOf(false) }
    var notice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    var vitalsForm by remember(accountId, selectedPatientId) { mutableStateOf(DoctorVitalsForm()) }
    var queueEntries by remember(accountId) { mutableStateOf<List<QueueEntry>>(emptyList()) }
    var queueError by remember(accountId) { mutableStateOf<String?>(null) }
    var queueReloadKey by remember(accountId) { mutableIntStateOf(0) }
    var queueLoading by remember(accountId) { mutableStateOf(true) }
    var selectedQueueFilter by rememberSaveable(accountId) { mutableIntStateOf(0) }
    // Bấm Hoàn tất ở hàng đợi thì mở thẳng phiếu khám, vì phải có chẩn đoán mới đóng được lượt.
    var completingPatientId by remember(accountId) { mutableStateOf<Long?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val vault = remember(repository) { MediaVault(context) { repository?.remoteClient } }
    val bookingRepository = remember(context, repository) {
        repository?.let { BookingCheckInRepository(context, appointmentRepository = it) }
    }

    // Lượt khám hôm nay của bệnh nhân đang mở; hàng đợi đã xếp đang khám, đang chờ, chưa check-in.
    val activeEntry = queueEntries.firstOrNull {
        it.patientId == selectedPatientId && it.status != AppointmentStatus.COMPLETED && it.dateIso <= LocalDate.now().toString()
    }
    val activeVisitId = activeEntry?.takeIf { it.status != "CHO_CHECK_IN" }?.appointmentId

    LaunchedEffect(accountId, queueReloadKey) {
        val bookings = bookingRepository
        if (bookings != null && accountId > 0L) {
            try {
                queueEntries = withContext(Dispatchers.IO) { bookings.getClinicQueueForStaff(accountId) }
                queueError = null
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                queueError = "Không cập nhật được hàng đợi. Danh sách bên dưới có thể đã cũ."
            }
        }
        queueLoading = false
    }

    AutoRefreshEffect(key = accountId, enabled = repository != null && accountId > 0L) { queueReloadKey++ }

    LaunchedEffect(accountId, selectedPatientId, reloadKey) {
        if (selectedPatientId == null) return@LaunchedEffect
        if (repository == null || accountId < 0L) {
            uiState = UiState.Empty(title = "Chưa đăng nhập", message = "Đăng nhập tài khoản bác sĩ để mở phiếu khám.")
            return@LaunchedEffect
        }
        val loaded: UiState<DoctorExamData> = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientForRequest(accountId, selectedPatientId)
                if (patient == null) {
                    UiState.Empty(
                        title = "Không mở được hồ sơ",
                        message = "Hồ sơ đã bị xóa, đã gộp hoặc không thuộc quyền xem của bạn."
                    )
                } else {
                    UiState.Success(
                        DoctorExamData(
                            patient = patient,
                            allergies = repository.getAllergiesForPatient(patient.id, accountId),
                            declaredAllergies = repository.getPendingAllergyDeclarations(patient.id, accountId),
                            encounters = repository.getEncountersForPatient(patient.id, accountId),
                            orders = repository.getLabOrdersWithResultsForPatient(patient.id, accountId),
                            prescriptions = repository.getPrescriptionsForPatient(patient.id, accountId),
                            doctorId = repository.getDoctorByAccountId(accountId)?.id
                        )
                    )
                }
            }.getOrElse { exception ->
                UiState.Error(
                    title = "Không thể tải dữ liệu khám",
                    message = exception.message?.takeIf { it.isNotBlank() } ?: "Vui lòng thử lại sau."
                )
            }
        }
        uiState = loaded
    }

    fun showDialog(dialog: ExamDialog) {
        dialogError = null
        openDialog = dialog
    }

    /** Chạy một thao tác ghi: khóa bấm lặp, báo lỗi ngay trong hộp thoại đang mở hoặc trên màn hình. */
    fun runAction(action: () -> BookingActionResult<*>) {
        if (isBusy) return
        isBusy = true
        dialogError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    action()
                } catch (error: ApiException) {
                    BookingActionResult.Error(error.message ?: "Máy chủ chưa xử lý được yêu cầu.")
                } catch (error: SQLException) {
                    Log.e("DoctorExam", "Could not save", error)
                    BookingActionResult.Error("Không lưu được dữ liệu. Vui lòng thử lại.")
                }
            }
            isBusy = false
            when (result) {
                is BookingActionResult.Success<*> -> {
                    openDialog = null
                    notice = ActionNotice(result.message)
                    (result.data as? QueueEntry)?.let { onOpenPatientExam(it.patientId) }
                }
                is BookingActionResult.Error ->
                    if (openDialog != null) dialogError = result.message else notice = ActionNotice(result.message, true)
            }
            queueReloadKey++
            reloadKey++
        }
    }

    fun outcome(succeeded: Boolean, success: String, failure: String): BookingActionResult<Unit> =
        if (succeeded) BookingActionResult.Success(Unit, success) else BookingActionResult.Error(failure)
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
            hasAlertNotifications = hasUnreadNotifications,
            showNotificationDot = false,
            onNotificationClick = { onNotificationClick?.invoke() },
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareNotice(notice = notice, onDismiss = { notice = null })
            if (selectedPatientId == null) {
                DoctorQueueCard(
                    accountId = accountId,
                    entries = queueEntries,
                    isLoading = queueLoading,
                    errorMessage = queueError,
                    isBusy = isBusy,
                    selectedFilter = selectedQueueFilter,
                    onFilterChange = { selectedQueueFilter = it },
                    onRefresh = { queueReloadKey++ },
                    onCallNext = { bookingRepository?.let { repo -> runAction { repo.callNextPatient(accountId) } } },
                    onOpenPatientExam = onOpenPatientExam,
                    onAdvance = { entry, nextStatus ->
                        if (nextStatus == AppointmentStatus.COMPLETED) {
                            completingPatientId = entry.patientId
                            onOpenPatientExam(entry.patientId)
                        } else bookingRepository?.let { repo ->
                            runAction { repo.advanceQueueStatus(accountId, entry.appointmentId, nextStatus) }
                        }
                    },
                    onAbsent = { entry -> bookingRepository?.let { repo -> runAction { repo.markAbsent(accountId, entry.appointmentId) } } },
                    onRecall = { entry -> bookingRepository?.let { repo -> runAction { repo.recall(accountId, entry.appointmentId) } } }
                )            } else {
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
                val myDoctorId = data.doctorId
                val mine = data.encounters.filter { myDoctorId == null || it.doctorId == myDoctorId }
                val encounterToUpdate = mine.firstOrNull { activeVisitId != null && it.appointmentId == activeVisitId }
                    ?: mine.firstOrNull { it.status == "DRAFT" && (it.appointmentId == null || activeVisitId == null) }

                LaunchedEffect(completingPatientId, patient.id) {
                    if (completingPatientId == patient.id) {
                        completingPatientId = null
                        showDialog(ExamDialog.EncounterForm(encounterToUpdate))
                    }
                }

                if (data.allergies.isNotEmpty()) {
                    MedCareAlertBanner(
                        icon = Icons.Default.Warning,
                        title = "CẢNH BÁO DỊ ỨNG ĐÃ GHI NHẬN",
                        message = data.allergies.joinToString("; ") {
                            "${it.substance}: ${it.reaction ?: "chưa rõ biểu hiện"} (${ClinicLabels.severity(it.severity).lowercase()})"
                        }
                    )
                }

                if (data.declaredAllergies.isNotEmpty()) {
                    MedCareCard(containerColor = MaterialTheme.medCareColors.warningContainer) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(
                                "Khai báo dị ứng chờ xác nhận",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.medCareColors.onWarningContainer
                            )
                            data.declaredAllergies.forEach { item ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        listOfNotNull(item.substance, item.reaction).joinToString(": "),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.medCareColors.onWarningContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { showDialog(ExamDialog.ConfirmAllergy(item)) }) { Text("Xác nhận") }
                                }
                            }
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
                                    text = listOfNotNull(
                                        patient.medicalRecordCode,
                                        patient.gender,
                                        patient.dateOfBirth?.let(ClinicSchedule::formatDate)
                                    ).joinToString(", "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        activeEntry?.let { entry ->
                            HorizontalDivider()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MedCareStatusBadge(text = AppointmentStatus.label(entry.status))
                                Text(
                                    listOfNotNull(entry.queueNumber?.let { "Số $it" }, entry.timeRange, entry.roomName).joinToString(", "),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            entry.reason?.takeIf(String::isNotBlank)?.let {
                                Text("Bệnh nhân khai: $it", style = MaterialTheme.typography.bodyMedium)
                            }
                            val hasXray = data.orders.any {
                                it.orderStatus != "DA_HUY" && XrayAdvisor.isXray(it.description) &&
                                    (it.result == null || it.encounterId == encounterToUpdate?.id)
                            }
                            if (entry.xraySuggested && !hasXray && entry.status != "CHO_CHECK_IN") {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("Gợi ý ${XrayAdvisor.ORDER_NAME}", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Triệu chứng khi đặt lịch: ${XrayAdvisor.matchedSigns(entry.reason.orEmpty()).joinToString(", ")}. " +
                                                "Hỏi khả năng mang thai trước khi chỉ định.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        MedCareTonalButton(
                                            text = "Xác nhận chỉ định X-quang",
                                            enabled = !isBusy,
                                            onClick = {
                                                repository?.let { source ->
                                                    runAction {
                                                        val encounterId = source.openEncounterId(accountId, patient.id, activeVisitId)
                                                        outcome(
                                                            encounterId != null && source.createLabOrder(
                                                                accountId, patient.id, encounterId, "CHAN_DOAN_HINH_ANH", XrayAdvisor.ORDER_NAME
                                                            ) != null,
                                                            "Đã gửi chỉ định ${XrayAdvisor.ORDER_NAME} cho bệnh nhân.",
                                                            "Không tạo được chỉ định. Vui lòng thử lại."
                                                        )
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                            entry.absentUntil?.let { until ->
                                AbsentRow(until, entry.patientName, enabled = !isBusy) {
                                    bookingRepository?.let { repo -> runAction { repo.recall(accountId, entry.appointmentId) } }
                                }
                            }
                            val next = when (entry.status) {
                                "CHO_CHECK_IN" -> "Check-in cho bệnh nhân" to AppointmentStatus.CHECKED_IN
                                "DANG_CHO_KHAM" -> if (entry.absentUntil == null) "Bắt đầu khám" to AppointmentStatus.IN_PROGRESS else null
                                else -> null
                            }
                            next?.let { (label, status) ->
                                MedCareTonalButton(
                                    text = label,
                                    icon = Icons.Default.MedicalServices,
                                    enabled = !isBusy,
                                    onClick = {
                                        bookingRepository?.let { repo ->
                                            runAction { repo.advanceQueueStatus(accountId, entry.appointmentId, status) }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                DoctorVitalsCard(
                    vitals = latestVitalsEncounter?.vitals,
                    recordedAt = latestVitalsEncounter?.time,
                    onEdit = {
                        vitalsForm = DoctorVitalsForm.from(
                            encounterToUpdate?.vitals ?: latestVitalsEncounter?.vitals
                        )
                        showDialog(ExamDialog.VitalsForm)
                    }
                )

                if (openDialog == ExamDialog.VitalsForm) {
                    MedCareFormDialog(
                        title = "Cập nhật chỉ số sinh hiệu",
                        confirmText = "Lưu sinh hiệu",
                        isBusy = isBusy,
                        error = dialogError,
                        onDismiss = { openDialog = null },
                        onConfirm = {
                            val (vitals, validationError) = vitalsForm.toVitalsOrError()
                            if (vitals == null) {
                                dialogError = validationError
                            } else if (repository != null) {
                                runAction {
                                    val saved = if (encounterToUpdate != null) {
                                        repository.recordEncounterVitals(accountId, patient.id, encounterToUpdate.id, vitals)
                                    } else {
                                        repository.saveEncounter(
                                            accountId, patient.id, null, activeVisitId, activeEntry?.reason.orEmpty(), "", "", vitals, false
                                        ) != null
                                    }
                                    outcome(saved, "Đã lưu chỉ số sinh hiệu vào bệnh án.", "Không lưu được sinh hiệu. Kiểm tra quyền truy cập rồi thử lại.")
                                }
                            }
                        }
                    ) {
                        MedCareFormSection("Tim mạch và đường huyết") {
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
                        }
                        MedCareFormSection("Hô hấp và thể trạng") {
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
                                message = "Mở phiếu khám bên dưới để ghi triệu chứng và chẩn đoán."
                            )
                        } else {
                            data.encounters.forEach { enc ->
                                val canEdit = myDoctorId != null && enc.doctorId == myDoctorId
                                MedCareCard(onClick = if (canEdit) ({ showDialog(ExamDialog.EncounterForm(enc)) }) else null) {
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
                                                text = ClinicSchedule.formatDateTime(enc.time),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            MedCareStatusBadge(
                                                text = ClinicLabels.encounter(enc.status)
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
                                                text = "Dặn dò: ${enc.notes}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (canEdit) {
                                            Text(
                                                "Chạm để mở phiếu",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        MedCareSectionHeader(
                            title = "Chỉ định và kết quả",
                            actionLabel = "Thêm chỉ định",
                            onActionClick = { showDialog(ExamDialog.LabOrder) }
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
                                            Text(ord.description, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                            MedCareStatusBadge(
                                                text = when {
                                                    ord.orderStatus == "DA_HUY" -> "Đã hủy"
                                                    ord.result != null -> "Có kết quả"
                                                    else -> "Chờ kết quả"
                                                }
                                            )
                                        }
                                        Text(
                                            "${ClinicLabels.orderType(ord.orderType)}, ${ord.doctorName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        ord.result?.let { result ->
                                            val flag = LabReference.evaluate(result.value, result.referenceRange)
                                            Text(
                                                text = listOfNotNull(
                                                    listOfNotNull(result.value, result.unit).joinToString(" "),
                                                    flag?.label,
                                                    result.referenceRange?.takeIf(String::isNotBlank)?.let { "tham chiếu $it" }
                                                ).joinToString(", "),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (flag == null || flag == LabFlag.NORMAL) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.error
                                                }
                                            )
                                        }
                                        ord.result?.imageRef?.let { ImagingPreview(it, ord.description, vault) }
                                        if (ord.orderStatus != "DA_HUY") {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(onClick = { showDialog(ExamDialog.ResultForm(ord)) }) {
                                                    Text(if (ord.result == null) "Nhập kết quả" else "Sửa kết quả")
                                                }
                                                if (ord.result == null) {
                                                    TextButton(onClick = { showDialog(ExamDialog.CancelOrder(ord)) }) {
                                                        Text("Hủy chỉ định", color = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                            }
                                        }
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
                            data.prescriptions.byVisit().forEach { visit ->
                                PrescriptionHeader(visit)
                                visit.forEach { MedicationCourse(it) }
                            }                        }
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
                            text = "Thao tác khám",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        MedCarePrimaryButton(
                            text = if (encounterToUpdate == null) "Mở phiếu khám" else "Tiếp tục phiếu khám",
                            icon = Icons.Default.EditNote,
                            enabled = !isBusy,
                            onClick = { showDialog(ExamDialog.EncounterForm(encounterToUpdate)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 2
                        ) {
                            val half = Modifier.weight(1f)
                            MedCareTonalButton("Kê đơn", { onNavigateToPrescription(patient.id) }, half, Icons.AutoMirrored.Filled.ReceiptLong)
                            MedCareTonalButton("Chỉ định CLS", { showDialog(ExamDialog.LabOrder) }, half, Icons.Default.Science)
                            MedCareTonalButton("Thêm dị ứng", { showDialog(ExamDialog.AllergyForm) }, half, Icons.Default.Warning)
                            MedCareTonalButton("Hẹn tái khám", { showDialog(ExamDialog.FollowUp) }, half, Icons.Default.EventRepeat)
                        }
                        MedCareTonalButton(
                            text = "Gọi bệnh nhân tiếp theo",
                            icon = Icons.Default.Person,
                            enabled = !isBusy,
                            onClick = { bookingRepository?.let { repo -> runAction { repo.callNextPatient(accountId) } } },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                val store = repository
                if (store != null) when (val dialog = openDialog) {
                    is ExamDialog.EncounterForm -> EncounterDialog(
                        patientName = patient.fullName,
                        existing = dialog.encounter,
                        visitReason = activeEntry?.reason,
                        isBusy = isBusy,
                        error = dialogError,
                        onSave = { symptoms, diagnosis, notes, type, complete ->
                            runAction {
                                val saved = store.saveEncounter(
                                    accountId, patient.id, dialog.encounter?.id,
                                    if (dialog.encounter == null || dialog.encounter.status == "DRAFT") activeVisitId else null,
                                    symptoms, diagnosis, notes, null, complete, type
                                )
                                outcome(
                                    saved != null,
                                    if (complete) "Đã lưu chẩn đoán và gửi thông báo cho bệnh nhân." else "Đã lưu nháp phiếu khám.",
                                    "Không lưu được phiếu khám. Kiểm tra nội dung rồi thử lại."
                                )
                            }
                        },
                        onDismiss = { openDialog = null }
                    )
                    ExamDialog.LabOrder -> LabOrderDialog(
                        patientName = patient.fullName,
                        isBusy = isBusy,
                        error = dialogError,
                        onCreate = { type, description ->
                            selectedTab = 1
                            runAction {
                                val encounterId = store.openEncounterId(accountId, patient.id, activeVisitId)
                                outcome(
                                    encounterId != null && store.createLabOrder(accountId, patient.id, encounterId, type, description) != null,
                                    "Đã gửi chỉ định $description cho bệnh nhân.",
                                    "Không tạo được chỉ định. Vui lòng thử lại."
                                )
                            }
                        },
                        onDismiss = { openDialog = null }
                    )
                    is ExamDialog.ResultForm -> LabResultDialog(
                        order = dialog.order,
                        isBusy = isBusy,
                        error = dialogError,
                        vault = vault,
                        isDemo = !store.isRemoteApiEnabled,
                        onSave = { value, unit, range, imageRef ->
                            runAction {
                                val saved = store.saveLabResult(
                                    accountId, patient.id, dialog.order.orderId, value, unit, range, imageRef
                                )
                                when (saved) {
                                    is LabResultOperationResult.Success ->
                                        BookingActionResult.Success(Unit, "Đã trả kết quả ${dialog.order.description}.")
                                    is LabResultOperationResult.Error -> BookingActionResult.Error(saved.message)
                                }
                            }
                        },
                        onDismiss = { openDialog = null }
                    )
                    is ExamDialog.CancelOrder -> MedCareFormDialog(
                        title = "Hủy chỉ định?",
                        confirmText = "Hủy chỉ định",
                        isDestructive = true,
                        isBusy = isBusy,
                        error = dialogError,
                        onConfirm = {
                            runAction {
                                outcome(
                                    store.cancelLabOrder(accountId, dialog.order.orderId),
                                    "Đã hủy chỉ định ${dialog.order.description}.",
                                    "Không hủy được. Chỉ bác sĩ ra chỉ định mới được hủy."
                                )
                            }
                        },
                        onDismiss = { openDialog = null }
                    ) { Text("Bệnh nhân sẽ được báo không cần thực hiện ${dialog.order.description}.") }
                    ExamDialog.AllergyForm -> AllergyDialog(
                        patientName = patient.fullName,
                        isBusy = isBusy,
                        error = dialogError,
                        onSave = { substance, reaction, severity ->
                            runAction {
                                when (val saved = store.savePatientAllergy(accountId, patient.id, substance, reaction, severity)) {
                                    is AllergyOperationResult.Success ->
                                        BookingActionResult.Success(Unit, "Đã ghi nhận dị ứng ${saved.allergy.substance}.")
                                    is AllergyOperationResult.Error -> BookingActionResult.Error(saved.message)
                                }
                            }
                        },
                        onDismiss = { openDialog = null }
                    )
                    is ExamDialog.ConfirmAllergy -> AllergyDialog(
                        patientName = patient.fullName,
                        isBusy = isBusy,
                        error = dialogError,
                        declared = dialog.allergy,
                        onSave = { _, reaction, severity ->
                            runAction {
                                when (val saved = store.confirmPatientAllergy(accountId, dialog.allergy.id, reaction, severity)) {
                                    is AllergyOperationResult.Success ->
                                        BookingActionResult.Success(Unit, "Đã xác nhận dị ứng ${saved.allergy.substance}.")
                                    is AllergyOperationResult.Error -> BookingActionResult.Error(saved.message)
                                }
                            }
                        },
                        onDismiss = { openDialog = null }
                    )
                    ExamDialog.FollowUp -> FollowUpDialog(
                        patientName = patient.fullName,
                        isBusy = isBusy,
                        error = dialogError,
                        onSchedule = { days, note ->
                            bookingRepository?.let { repo ->
                                runAction { repo.scheduleFollowUp(accountId, patient.id, days, note) }
                            }
                        },
                        onDismiss = { openDialog = null }
                    )
                    ExamDialog.VitalsForm, null -> Unit
                }
            }
            }
        }
    }
}

private sealed interface ExamDialog {
    data object VitalsForm : ExamDialog
    data object LabOrder : ExamDialog
    data object AllergyForm : ExamDialog
    data object FollowUp : ExamDialog
    data class EncounterForm(val encounter: Encounter?) : ExamDialog
    data class ResultForm(val order: LabOrderWithResult) : ExamDialog
    data class CancelOrder(val order: LabOrderWithResult) : ExamDialog
    data class ConfirmAllergy(val allergy: PatientAllergy) : ExamDialog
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
                                ?.let { "Đo lúc ${ClinicSchedule.formatDateTime(it)}" }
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DoctorVitalTile("Chiều cao", vitals?.height.displayVital(), "cm", Modifier.weight(1f))
                DoctorVitalTile("BMI", vitals?.let(VitalSigns::bmi).displayVital(), "kg/m²", Modifier.weight(1f))
            }
            vitals?.let(VitalSigns::assess).orEmpty().filter { it.level != VitalLevel.NORMAL }.forEach { item ->
                Text(
                    "${item.name} ${item.value}: ${item.note}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.level == VitalLevel.ALERT) MaterialTheme.colorScheme.error else MaterialTheme.medCareColors.warning
                )
            }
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
    isBusy: Boolean,
    selectedFilter: Int,
    onFilterChange: (Int) -> Unit,
    onRefresh: () -> Unit,
    onCallNext: () -> Unit,
    onOpenPatientExam: (Long) -> Unit,
    onAdvance: (QueueEntry, String) -> Unit,
    onAbsent: (QueueEntry) -> Unit,
    onRecall: (QueueEntry) -> Unit
) {
    val todayIso = LocalDate.now().toString()
    val today = entries.filter { it.dateIso <= todayIso }
    val upcoming = entries.filter { it.dateIso > todayIso }
    val waitingCount = today.count { it.status == "DANG_CHO_KHAM" }
    val inProgressCount = today.count { it.status == "DANG_KHAM" }
    val filteredEntries = when (selectedFilter) {
        1 -> today.filter { it.status == "DANG_CHO_KHAM" }
        2 -> today.filter { it.status == "DANG_KHAM" }
        3 -> upcoming
        else -> today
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
                        text = "Hôm nay ${today.size} lượt, sắp tới ${upcoming.size} lịch",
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
                    value = today.count { it.status == AppointmentStatus.COMPLETED },
                    label = "Đã xong"
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MedCareFilterChip(
                    title = "Hôm nay",
                    selected = selectedFilter == 0,
                    count = today.size,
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
                MedCareFilterChip(
                    title = "Sắp tới",
                    selected = selectedFilter == 3,
                    count = upcoming.size,
                    onClick = { onFilterChange(3) }
                )
            }
            QueueDiagram(today) { onOpenPatientExam(it.patientId) }
            MedCarePrimaryButton(
                text = "Gọi bệnh nhân tiếp theo",
                icon = Icons.Default.Person,
                enabled = waitingCount > 0 && !isBusy,
                loading = isBusy,
                onClick = onCallNext,
                modifier = Modifier.fillMaxWidth()
            )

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
                    text = if (selectedFilter == 0) "Hôm nay chưa có lịch khám nào." else "Không có bệnh nhân ở mục này.",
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
                        enabled = accountId > 0L && !isBusy,
                        onOpenPatientExam = onOpenPatientExam,
                        onAdvance = onAdvance,
                        onAbsent = onAbsent,
                        onRecall = onRecall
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
    enabled: Boolean,
    onOpenPatientExam: (Long) -> Unit = {},
    onAdvance: (QueueEntry, String) -> Unit,
    onAbsent: (QueueEntry) -> Unit = {},
    onRecall: (QueueEntry) -> Unit = {}
) {
    val isInProgress = entry.status == "DANG_KHAM"
    val containerColor by animateColorAsState(
        if (isInProgress) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        label = "queueCard"
    )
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
        "CHO_CHECK_IN" -> if (entry.isToday) "Check-in" to "DA_CHECK_IN" else null to null
        "DANG_CHO_KHAM" -> if (entry.absentUntil == null) "Gọi khám" to "DANG_KHAM" else null to null
        "DANG_KHAM" -> "Hoàn tất" to "HOAN_THANH"
        else -> null to null
    }
    val formattedTime = "${entry.timeRange}, ${ClinicSchedule.formatDate(entry.dateIso)}"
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
        onClick = { onOpenPatientExam(entry.patientId) }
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
                            contentDescription = entry.queueNumber?.let { "Số thứ tự $it" } ?: "Chưa có số thứ tự"
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = entry.queueNumber?.toString() ?: "–",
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
                            text = AppointmentStatus.label(entry.status),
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
                            enabled = enabled,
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
                val absentUntil = entry.absentUntil
                if (absentUntil != null) {
                    AbsentRow(absentUntil, entry.patientName, enabled) { onRecall(entry) }
                } else if (entry.isToday && entry.status in listOf("DANG_CHO_KHAM", "DANG_KHAM")) {
                    MedCareTonalButton(
                        text = "Vắng mặt",
                        icon = Icons.Default.PersonOff,
                        enabled = enabled,
                        onClick = { onAbsent(entry) },
                        containerColor = MaterialTheme.medCareColors.warningContainer,
                        contentColor = MaterialTheme.medCareColors.onWarningContainer,
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = "Báo ${entry.patientName} vắng mặt"
                        }
                    )
                }
            }
        }
    }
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
                    dateIso = "2026-12-09",
                    timeRange = "10:30 - 11:00",
                    status = "CHO_CHECK_IN",
                    checkedInAt = null
                ),
                enabled = true,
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
                    dateIso = "2026-12-09",
                    timeRange = "08:00 - 08:30",
                    status = "DANG_KHAM",
                    checkedInAt = "08:05"
                ),
                enabled = true,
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
