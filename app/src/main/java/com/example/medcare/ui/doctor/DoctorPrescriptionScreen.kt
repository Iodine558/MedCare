package com.example.medcare.ui.doctor

import android.database.SQLException
import android.util.Log
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.*
import java.time.LocalDate
import com.example.medcare.ui.components.*
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DoctorPrescriptionData(
    val patient: Patient,
    val allergies: List<Allergy>,
    val prescriptions: List<Prescription>,
    val medicines: List<Medicine>,
    val doctorId: Long?
)

private sealed interface RxDialog {
    data class Edit(val prescription: Prescription?, val medicine: Medicine?) : RxDialog
    data class Delete(val prescription: Prescription) : RxDialog
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorPrescriptionScreen(
    accountId: Long = -1L,
    selectedPatientId: Long? = null,
    repository: MedCareRepository? = null,
    hasUnreadNotifications: Boolean = false,
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    var search by rememberSaveable(accountId) { mutableStateOf("") }
    var selectedCategory by rememberSaveable(accountId) { mutableStateOf<String?>(null) }
    var uiState by remember(accountId, selectedPatientId) { mutableStateOf<UiState<DoctorPrescriptionData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var dialog by remember(accountId) { mutableStateOf<RxDialog?>(null) }
    var dialogError by remember(accountId) { mutableStateOf<String?>(null) }
    var isBusy by remember(accountId) { mutableStateOf(false) }
    var notice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(accountId, selectedPatientId, reloadKey) {
        if (repository == null || accountId <= 0L || selectedPatientId == null) {
            uiState = UiState.Empty(
                title = "Chưa chọn bệnh nhân",
                message = "Chọn bệnh nhân từ Hồ sơ BN hoặc hàng đợi trước khi kê đơn."
            )
            return@LaunchedEffect
        }
        val loaded: UiState<DoctorPrescriptionData> = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientForRequest(accountId, selectedPatientId)
                if (patient == null) {
                    UiState.Empty(title = "Không mở được hồ sơ", message = "Hồ sơ không còn hoặc không thuộc quyền xem của bạn.")
                } else {
                    UiState.Success(
                        DoctorPrescriptionData(
                            patient = patient,
                            allergies = repository.getAllergiesForPatient(patient.id, accountId),
                            prescriptions = repository.getPrescriptionsForPatient(patient.id, accountId),
                            medicines = repository.searchMedicines(),
                            doctorId = repository.getDoctorByAccountId(accountId)?.id
                        )
                    )
                }
            }.getOrElse {
                UiState.Error(title = "Không thể tải đơn thuốc", message = "Có lỗi khi đọc dữ liệu. Bấm Thử lại, nếu vẫn lỗi hãy mở lại ứng dụng.")
            }
        }
        uiState = loaded
    }

    fun open(next: RxDialog) {
        dialogError = null
        dialog = next
    }

    fun save(success: String, failure: String, action: () -> Boolean) {
        if (isBusy) return
        isBusy = true
        dialogError = null
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    if (action()) null else failure
                } catch (exception: ApiException) {
                    exception.message ?: failure
                } catch (exception: SQLException) {
                    Log.e("DoctorPrescription", "Could not save prescription", exception)
                    failure
                }
            }
            isBusy = false
            if (error == null) {
                dialog = null
                notice = ActionNotice(success)
                reloadKey++
            } else {
                dialogError = error
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "Kê đơn thuốc",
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
            MedCareTonalButton(
                text = "Quay lại phiếu khám",
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            )
            MedCareNotice(notice = notice, onDismiss = { notice = null })
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải thông tin kê đơn...",
                onRetry = { reloadKey++ }
            ) { data ->
                val patient = data.patient
                MedCareCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(patient.fullName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Mã hồ sơ ${patient.medicalRecordCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            MedCareStatusBadge(text = "${data.prescriptions.size} thuốc")
                        }
                        if (data.allergies.isEmpty()) {
                            Text(
                                "Chưa ghi nhận dị ứng. Hỏi lại bệnh nhân trước khi kê thuốc.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            MedCareAlertBanner(
                                icon = Icons.Default.Warning,
                                title = "LƯU Ý DỊ ỨNG",
                                message = data.allergies.joinToString(", ") {
                                    "${it.substance} (${ClinicLabels.severity(it.severity).lowercase()})"
                                }
                            )
                        }
                    }
                }

                MedCareSectionHeader(title = "Thuốc đã kê")
                if (data.prescriptions.isEmpty()) {
                    Text(
                        "Đơn đang trống. Chọn thuốc trong danh mục bên dưới.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                data.prescriptions.forEach { rx ->
                    val isMine = data.doctorId != null && rx.doctorId == data.doctorId
                    MedCareCard {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rx.medicine, style = MaterialTheme.typography.titleMedium)
                                    rx.dosage?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                                }
                                if (isMine) {
                                    IconButton(onClick = {
                                        open(RxDialog.Edit(rx, data.medicines.firstOrNull { it.name.equals(rx.medicine, true) }))
                                    }) { Icon(Icons.Default.Edit, contentDescription = "Chỉnh sửa ${rx.medicine}") }
                                    IconButton(onClick = { open(RxDialog.Delete(rx)) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Xóa ${rx.medicine}", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            Text(
                                rx.instructions?.takeIf(String::isNotBlank) ?: "Theo chỉ định bác sĩ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                listOfNotNull(
                                    rx.prescribedAt?.let { "Kê lúc ${ClinicSchedule.formatDateTime(it)}" },
                                    rx.start?.let { "uống từ ${ClinicSchedule.formatDate(it.toString())}" },
                                    rx.durationDays?.let { "$it ngày" }
                                ).joinToString(", "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (!isMine) {
                                Text(
                                    "Do ${rx.doctorName ?: "bác sĩ khác"} kê, chỉ xem",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                MedCareSectionHeader(title = "Danh mục thuốc")
                MedCareSearchField(value = search, onValueChange = { search = it }, placeholder = "Tìm tên thuốc hoặc hoạt chất")
                val categories = data.medicines.map { it.category }.distinct().sorted()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedCareFilterChip("Tất cả", selectedCategory == null, { selectedCategory = null })
                    categories.forEach { category ->
                        MedCareFilterChip(category, selectedCategory == category, { selectedCategory = category })
                    }
                }
                val query = search.trim()
                val matches = data.medicines.filter { medicine ->
                    (selectedCategory == null || medicine.category == selectedCategory) &&
                        (query.isEmpty() || medicine.name.contains(query, true) || medicine.activeIngredient.orEmpty().contains(query, true))
                }
                Column(modifier = Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (matches.isEmpty()) {
                        MedCareEmptyState(
                            title = "Không tìm thấy thuốc",
                            message = "Thử tên khác hoặc chọn nhóm Tất cả.",
                            icon = Icons.Default.LocalPharmacy
                        )
                    }
                    matches.forEach { medicine ->
                        val risk = MedicationSafety.allergyAlerts(medicine.name, medicine.activeIngredient, data.allergies)
                        MedCareCard {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(medicine.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        listOfNotNull(medicine.category, medicine.activeIngredient).joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    risk.firstOrNull()?.let {
                                        Text(
                                            if (it.level == SafetyLevel.CRITICAL) "Bệnh nhân dị ứng" else "Nguy cơ dị ứng chéo",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                                MedCareTonalButton(text = "Kê", onClick = { open(RxDialog.Edit(null, medicine)) })
                            }
                        }
                    }
                }

                val store = repository
                when (val current = dialog) {
                    is RxDialog.Edit -> PrescriptionDialog(
                        patientName = patient.fullName,
                        prescription = current.prescription,
                        medicine = current.medicine,
                        allergies = data.allergies,
                        otherMedicines = data.prescriptions.filter { it.id != current.prescription?.id }.map { rx ->
                            val known = data.medicines.firstOrNull { it.name.equals(rx.medicine, true) }
                            "${rx.medicine} ${known?.activeIngredient.orEmpty()}"
                        },
                        isBusy = isBusy,
                        error = dialogError,
                        onDismiss = { dialog = null },
                        onSave = { dosage, instructions, start, days, acceptedWarning ->
                            val name = current.prescription?.medicine ?: current.medicine?.name.orEmpty()
                            save("Đã lưu $name. Bệnh nhân đã nhận thông báo.", "Không lưu được thuốc. Vui lòng thử lại.") {
                                val existing = current.prescription
                                if (store == null) false
                                else if (existing == null) {
                                    store.createPrescription(
                                        accountId, patient.id, name, dosage, instructions, acceptedWarning = acceptedWarning,
                                        startDate = start, durationDays = days
                                    ) != null
                                } else {
                                    store.updatePrescription(
                                        accountId, existing.id, patient.id, name, dosage, instructions, startDate = start, durationDays = days
                                    ) != null
                                }
                            }
                        }
                    )
                    is RxDialog.Delete -> MedCareFormDialog(
                        title = "Bỏ thuốc khỏi đơn?",
                        confirmText = "Bỏ thuốc",
                        isDestructive = true,
                        isBusy = isBusy,
                        error = dialogError,
                        onDismiss = { dialog = null },
                        onConfirm = {
                            save("Đã bỏ ${current.prescription.medicine} khỏi đơn.", "Không xóa được thuốc này.") {
                                store?.deletePrescription(accountId, current.prescription.id, patient.id) == true
                            }
                        }
                    ) {
                        Text("${patient.fullName} sẽ được báo ngừng ${current.prescription.medicine}, giờ nhắc uống thuốc này cũng bị xóa.")
                    }
                    null -> Unit
                }
            }
        }
    }
}

/** Ví dụ "1 viên x 2 lần/ngày x 5 ngày (tổng 10 viên)". */
private val DOSAGE_FORMAT = Regex("""^([\d.,]+) (.+?) x ([1-4]) lần/ngày x \d+ ngày \(tổng""")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrescriptionDialog(
    patientName: String,
    prescription: Prescription?,
    medicine: Medicine?,
    allergies: List<Allergy>,
    otherMedicines: List<String>,
    isBusy: Boolean,
    error: String?,
    onSave: (dosage: String, instructions: String, start: LocalDate, days: Int, acceptedWarning: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val name = prescription?.medicine ?: medicine?.name.orEmpty()
    val unit = medicine?.unit?.lowercase() ?: prescription?.dosage?.let { DOSAGE_FORMAT.find(it) }?.groupValues?.get(2) ?: "viên"
    val dialogKey = "${prescription?.id}-${medicine?.id}"
    // Đơn tạo bằng biểu mẫu này đọc lại được thành từng ô; đơn viết tay thì sửa dạng chữ.
    val saved = remember(dialogKey) { prescription?.dosage?.let { DOSAGE_FORMAT.find(it) }?.groupValues }
    val isStructured = prescription == null || saved != null
    var perDose by rememberSaveable(dialogKey) { mutableStateOf(saved?.get(1) ?: "1") }
    var timesPerDay by rememberSaveable(dialogKey) { mutableIntStateOf(saved?.get(3)?.toInt() ?: 2) }
    var days by rememberSaveable(dialogKey) { mutableStateOf((prescription?.durationDays ?: 5).toString()) }
    var startText by rememberSaveable(dialogKey) {
        mutableStateOf(ClinicSchedule.formatDate((prescription?.start ?: LocalDate.now()).toString()))
    }
    val start = ProfileValidation.toIsoDate(startText)?.let { ClinicSchedule.parse(it)?.date }
    val startError = if (start == null || start.isBefore(prescription?.start ?: LocalDate.now())) "Từ hôm nay trở đi" else null
    var dosage by rememberSaveable(dialogKey) { mutableStateOf(prescription?.dosage.orEmpty()) }
    var instructions by rememberSaveable(dialogKey) {
        mutableStateOf(prescription?.instructions ?: medicine?.defaultUsage.orEmpty())
    }
    var accepted by rememberSaveable(dialogKey) { mutableStateOf(false) }
    val alerts = remember(dialogKey, allergies, otherMedicines) {
        MedicationSafety.allergyAlerts(name, medicine?.activeIngredient, allergies) +
            MedicationSafety.duplicateAlerts(name, medicine?.activeIngredient, otherMedicines)
    }
    val doseNumber = perDose.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 100 }
    val dayNumber = days.toIntOrNull()?.takeIf { it in 1..180 }
    val generated = if (doseNumber != null && dayNumber != null) {
        val total = kotlin.math.ceil(doseNumber * timesPerDay * dayNumber).toInt()
        "${VitalSigns.number(doseNumber)} $unit x $timesPerDay lần/ngày x $dayNumber ngày (tổng $total $unit)"
    } else null
    val finalDosage = if (isStructured) generated.orEmpty() else dosage

    MedCareFormDialog(
        title = if (prescription == null) "Kê $name" else "Sửa $name",
        subtitle = patientName,
        confirmText = "Lưu vào đơn",
        confirmEnabled = finalDosage.isNotBlank() && dayNumber != null && startError == null && (alerts.isEmpty() || accepted),
        isBusy = isBusy,
        error = error,
        onDismiss = onDismiss,
        onConfirm = {
            if (start != null && dayNumber != null) onSave(finalDosage, instructions, start, dayNumber, alerts.takeIf { it.isNotEmpty() }?.joinToString(" ") { it.message })
        }
    ) {
        alerts.forEach { alert ->
            val critical = alert.level == SafetyLevel.CRITICAL
            MedCareAlertBanner(
                icon = Icons.Default.Warning,
                title = alert.title,
                message = alert.message,
                containerColor = if (critical) MaterialTheme.colorScheme.errorContainer else MaterialTheme.medCareColors.warningContainer,
                contentColor = if (critical) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.medCareColors.onWarningContainer,
                accentColor = if (critical) MaterialTheme.colorScheme.error else MaterialTheme.medCareColors.warning
            )
        }
        MedCareFormSection("Liều lượng") {
            if (isStructured) {
                MedCareFormField(
                    "Mỗi lần", perDose, { perDose = it }, keyboardType = KeyboardType.Decimal, maxLength = 4, suffix = unit,
                    errorText = if (doseNumber == null) "Chưa hợp lệ" else null
                )
                Text("Số lần mỗi ngày", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..4).forEach { MedCareFilterChip("$it lần", timesPerDay == it, { timesPerDay = it }) }
                }
            } else {
                MedCareFormField("Liều dùng", dosage, { dosage = it }, maxLength = 300, minLines = 2)
            }
        }
        MedCareFormSection("Thời gian uống") {
            MedCareDateField(
                "Ngày bắt đầu", startText, { startText = it }, errorText = startError,
                selectable = (prescription?.start ?: LocalDate.now()).let { minOf(it, LocalDate.now()) }..LocalDate.now().plusDays(90)
            )
            MedCareFormField(
                "Số ngày", days, { days = it }, keyboardType = KeyboardType.Number, maxLength = 3, suffix = "ngày",
                errorText = if (dayNumber == null) "Từ 1 đến 180" else null
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("3", "5", "7", "14", "30").forEach { MedCareFilterChip("$it ngày", days == it, { days = it }) }
            }
            if (start != null && dayNumber != null) {
                Text(
                    "Uống từ ${ClinicSchedule.formatDate(start.toString())} tới hết ${ClinicSchedule.formatDate(PrescriptionSchedule.endDate(start, dayNumber).toString())}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        if (isStructured) generated?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        MedCareFormSection("Cách dùng") {
            MedCareFormField("Hướng dẫn cho bệnh nhân", instructions, { instructions = it }, minLines = 2)
            MedCareQuickPicks(
                listOf("Uống sau ăn", "Uống trước ăn 30 phút", "Uống trước khi ngủ", "Không uống rượu bia"), instructions, { instructions = it }
            )
        }
        if (alerts.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = accepted, role = Role.Checkbox, onValueChange = { accepted = it })
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(checked = accepted, onCheckedChange = null)
                Text("Tôi đã cân nhắc cảnh báo và vẫn kê thuốc này", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorPrescriptionScreenPreview() {
    MedCareTheme { DoctorPrescriptionScreen() }
}
