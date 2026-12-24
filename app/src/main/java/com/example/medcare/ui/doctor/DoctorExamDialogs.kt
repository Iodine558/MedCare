package com.example.medcare.ui.doctor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.example.medcare.data.MediaImportResult
import com.example.medcare.data.MediaVault
import com.example.medcare.data.XrayAdvisor
import com.example.medcare.ui.components.ImagingPreview
import com.example.medcare.ui.components.MedCareFormSection
import com.example.medcare.ui.components.MedCareQuickPicks
import com.example.medcare.ui.components.MedCareTonalButton
import kotlinx.coroutines.launch
import com.example.medcare.data.COMMON_LAB_TEMPLATES
import com.example.medcare.data.ClinicLabels
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.Encounter
import com.example.medcare.data.EncounterType
import com.example.medcare.data.PatientAllergy
import com.example.medcare.data.LabFlag
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.LabReference
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareFormField
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EncounterDialog(
    patientName: String,
    existing: Encounter?,
    visitReason: String?,
    isBusy: Boolean,
    error: String?,
    onSave: (symptoms: String, diagnosis: String, notes: String, type: EncounterType, complete: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var symptoms by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.symptoms?.takeIf(String::isNotBlank) ?: visitReason.orEmpty())
    }
    var diagnosis by rememberSaveable(existing?.id) { mutableStateOf(existing?.diagnosis.orEmpty()) }
    var notes by rememberSaveable(existing?.id) { mutableStateOf(existing?.notes.orEmpty()) }
    var type by rememberSaveable(existing?.id) { mutableStateOf(existing?.encounterType ?: EncounterType.OUTPATIENT) }
    val isCompleted = existing?.status == "COMPLETED"
    MedCareFormDialog(
        title = if (existing == null) "Phiếu khám mới" else "Phiếu khám ${existing.code}",
        subtitle = patientName,
        confirmText = if (isCompleted) "Lưu chỉnh sửa" else "Hoàn tất khám",
        confirmEnabled = diagnosis.isNotBlank(),
        secondaryText = if (isCompleted) null else "Lưu nháp",
        onSecondary = { onSave(symptoms, diagnosis, notes, type, false) },
        isBusy = isBusy,
        error = error,
        onConfirm = { onSave(symptoms, diagnosis, notes, type, true) },
        onDismiss = onDismiss
    ) {
        MedCareFormSection("Hình thức khám") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EncounterType.entries.forEach { MedCareFilterChip(it.label, type == it, { type = it }) }
            }
        }
        MedCareFormSection("1. Triệu chứng", hint = visitReason?.takeIf(String::isNotBlank)?.let { "Bệnh nhân khai: $it" }) {
            MedCareFormField("Triệu chứng", symptoms, { symptoms = it }, minLines = 2)
        }
        MedCareFormSection("2. Chẩn đoán", hint = "Bắt buộc khi hoàn tất. Chạm để chèn nhanh.") {
            MedCareFormField("Chẩn đoán", diagnosis, { diagnosis = it }, minLines = 2)
            MedCareQuickPicks(
                listOf("Viêm họng cấp", "Viêm phế quản cấp", "Tăng huyết áp", "Viêm dạ dày", "Rối loạn tiền đình", "Theo dõi viêm phổi"),
                diagnosis, { diagnosis = it }
            )
        }
        MedCareFormSection("3. Dặn dò cho bệnh nhân") {
            MedCareFormField("Dặn dò", notes, { notes = it }, minLines = 2)
            MedCareQuickPicks(
                listOf("Uống nhiều nước ấm", "Nghỉ ngơi, tránh gắng sức", "Đo huyết áp mỗi sáng", "Khám lại ngay nếu sốt cao hoặc khó thở"),
                notes, { notes = it }
            )
        }
        Text(
            "Khi hoàn tất, chẩn đoán, dặn dò và đơn thuốc kèm giờ kê được gửi tới bệnh nhân, lượt khám được đóng.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LabOrderDialog(
    patientName: String,
    isBusy: Boolean,
    error: String?,
    onCreate: (type: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    var type by rememberSaveable { mutableStateOf("XET_NGHIEM") }
    var description by rememberSaveable { mutableStateOf("") }
    MedCareFormDialog(
        title = "Chỉ định cận lâm sàng",
        subtitle = patientName,
        confirmText = "Gửi chỉ định",
        confirmEnabled = description.isNotBlank(),
        isBusy = isBusy,
        error = error,
        onConfirm = { onCreate(type, description) },
        onDismiss = onDismiss
    ) {
        MedCareFormSection("Loại dịch vụ") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("XET_NGHIEM", "CHAN_DOAN_HINH_ANH", "THAM_DO_CHUC_NANG").forEach {
                    MedCareFilterChip(ClinicLabels.orderType(it), type == it, {
                        type = it
                        if (COMMON_LAB_TEMPLATES.any { template -> template.name == description && template.type != it }) description = ""
                    })
                }
            }
        }
        MedCareFormField("Tên chỉ định", description, { description = it }, maxLength = 200)
        Text("Chọn nhanh", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            COMMON_LAB_TEMPLATES.filter { it.type == type }.forEach { template ->
                MedCareFilterChip(
                    title = template.name,
                    selected = description == template.name,
                    onClick = {
                        description = template.name
                        type = template.type
                    }
                )
            }
        }
    }
}

@Composable
internal fun LabResultDialog(
    order: LabOrderWithResult,
    isBusy: Boolean,
    error: String?,
    vault: MediaVault,
    isDemo: Boolean,
    onSave: (value: String, unit: String, range: String, imageRef: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var imageRef by rememberSaveable(order.orderId) { mutableStateOf(order.result?.imageRef) }
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    var uploadError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            uploadProgress = 0f
            uploadError = null
            scope.launch {
                when (val result = vault.import(uri) { uploadProgress = it }) {
                    is MediaImportResult.Success -> imageRef = result.media.ref
                    is MediaImportResult.Error -> uploadError = result.message
                }
                uploadProgress = null
            }
        }
    }
    val template = COMMON_LAB_TEMPLATES.firstOrNull { it.name.equals(order.description, ignoreCase = true) }
    var value by rememberSaveable(order.orderId) { mutableStateOf(order.result?.value.orEmpty()) }
    var unit by rememberSaveable(order.orderId) { mutableStateOf(order.result?.unit ?: template?.unit.orEmpty()) }
    var range by rememberSaveable(order.orderId) {
        mutableStateOf(order.result?.referenceRange ?: template?.referenceRange.orEmpty())
    }
    val flag = LabReference.evaluate(value, range)
    MedCareFormDialog(
        title = "Kết quả cận lâm sàng",
        subtitle = order.description,
        confirmText = "Trả kết quả",
        confirmEnabled = value.isNotBlank() && uploadProgress == null,
        isBusy = isBusy,
        error = error,
        onConfirm = { onSave(value, unit, range, imageRef) },
        onDismiss = onDismiss
    ) {
        if (order.orderType == "CHAN_DOAN_HINH_ANH") {
            MedCareFormSection("Phim chụp", hint = "Bệnh nhân xem được phim này trong kết quả chẩn đoán hình ảnh.") {
                imageRef?.let { ImagingPreview(it, order.description, vault) }
                uploadProgress?.let { progress ->
                    Text("Đang tải phim lên ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
                uploadError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                MedCareTonalButton(
                    if (imageRef == null) "Chọn ảnh phim" else "Đổi ảnh phim",
                    { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    Modifier.fillMaxWidth(), enabled = uploadProgress == null
                )
                if (isDemo && XrayAdvisor.isXray(order.description) && imageRef != MediaVault.DEMO_XRAY) {
                    MedCareTonalButton("Dùng phim mẫu", { imageRef = MediaVault.DEMO_XRAY }, Modifier.fillMaxWidth(), enabled = uploadProgress == null)
                }
            }
        }
        MedCareFormField(
            "Kết quả", value, { value = it },
            minLines = if (order.orderType == "XET_NGHIEM") 1 else 3
        )
        if (XrayAdvisor.isXray(order.description)) {
            MedCareQuickPicks(
                listOf("Phổi hai bên sáng đều", "Bóng tim không to", "Góc sườn hoành nhọn", "Mờ thùy dưới phổi phải"), value, { value = it }
            )
        }
        if (order.orderType == "XET_NGHIEM") {
            MedCareFormField("Đơn vị", unit, { unit = it }, maxLength = 30)
            MedCareFormField("Khoảng tham chiếu", range, { range = it }, maxLength = 60, placeholder = "Ví dụ 3.9-5.5 hoặc < 5.2")
        }
        flag?.let {
            Text(
                "So với khoảng tham chiếu: ${it.label}",
                style = MaterialTheme.typography.titleSmall,
                color = if (it == LabFlag.NORMAL) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AllergyDialog(
    patientName: String,
    isBusy: Boolean,
    error: String?,
    onSave: (substance: String, reaction: String, severity: String) -> Unit,
    onDismiss: () -> Unit,
    declared: PatientAllergy? = null
) {
    var substance by rememberSaveable { mutableStateOf(declared?.substance.orEmpty()) }
    var reaction by rememberSaveable { mutableStateOf(declared?.reaction.orEmpty()) }
    var severity by rememberSaveable { mutableStateOf("Nhe") }
    MedCareFormDialog(
        title = if (declared == null) "Ghi nhận dị ứng" else "Xác nhận dị ứng ${declared.substance}",
        subtitle = patientName,
        confirmText = if (declared == null) "Lưu dị ứng" else "Xác nhận",
        confirmEnabled = substance.isNotBlank(),
        isBusy = isBusy,
        error = error,
        onConfirm = { onSave(substance, reaction, severity) },
        onDismiss = onDismiss
    ) {
        if (declared == null) {
            MedCareFormField("Thuốc hoặc chất gây dị ứng", substance, { substance = it }, maxLength = 100)
        }
        MedCareFormField("Biểu hiện", reaction, { reaction = it }, maxLength = 300, placeholder = "Phát ban, khó thở, sưng môi")
        Text("Mức độ", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Nhe", "TrungBinh", "Nang").forEach {
                MedCareFilterChip(ClinicLabels.severity(it), severity == it, { severity = it }, isAlert = it == "Nang")
            }
        }
        Text(
            "Dị ứng đã ghi sẽ được đối chiếu mỗi khi kê đơn và hiện trong hồ sơ của bệnh nhân.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FollowUpDialog(
    patientName: String,
    isBusy: Boolean,
    error: String?,
    onSchedule: (days: Int, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var days by rememberSaveable { mutableIntStateOf(7) }
    var custom by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val customDays = custom.toIntOrNull()
    val customError = if (custom.isNotBlank() && (customDays == null || customDays !in 1..180)) "Nhập từ 1 đến 180 ngày." else null
    val chosen = if (custom.isBlank()) days else customDays ?: 0
    MedCareFormDialog(
        title = "Hẹn tái khám",
        subtitle = patientName,
        confirmText = "Đặt lịch hẹn",
        confirmEnabled = chosen in 1..180,
        isBusy = isBusy,
        error = error,
        onConfirm = { onSchedule(chosen, note) },
        onDismiss = onDismiss
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 7, 14, 30, 90).forEach { option ->
                MedCareFilterChip("$option ngày", custom.isBlank() && days == option, {
                    days = option
                    custom = ""
                })
            }
        }
        MedCareFormField("Số ngày khác", custom, { custom = it }, keyboardType = KeyboardType.Number, maxLength = 3, errorText = customError)
        MedCareFormField("Mục đích tái khám", note, { note = it }, minLines = 2, maxLength = 300, placeholder = "Đánh giá lại huyết áp")
        if (chosen in 1..180) {
            Text(
                "Lịch sẽ vào khung giờ trống đầu tiên từ ${LocalDate.now().plusDays(chosen.toLong()).format(ClinicSchedule.DISPLAY_DATE)}. Bệnh nhân nhận thông báo và có thể hủy.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
