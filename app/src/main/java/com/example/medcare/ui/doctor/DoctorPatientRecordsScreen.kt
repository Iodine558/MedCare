package com.example.medcare.ui.doctor

import android.Manifest
import android.content.pm.PackageManager
import android.database.SQLException
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.medcare.data.*
import com.example.medcare.ui.components.*
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class RecordsData(
    val patients: List<Patient>,
    val duplicates: List<DuplicatePatientGroup>,
    val today: Map<Long, QueueEntry>,
    /** Hồ sơ có lượt khám thuộc loại đang lọc; null khi không lọc theo loại. */
    val ofType: Pair<EncounterType, Set<Long>>?
)

private sealed interface RecordDialog {
    data object Create : RecordDialog
    data class PickAccount(val accounts: List<PatientAccountOption>) : RecordDialog
    data class CreateForAccount(val account: PatientAccountOption) : RecordDialog
    data class Edit(val patient: Patient) : RecordDialog
    data class Delete(val patient: Patient) : RecordDialog
    data class Merge(val group: DuplicatePatientGroup) : RecordDialog
    data class ChangeStatus(val visit: QueueEntry) : RecordDialog
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorPatientRecordsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    hasUnreadNotifications: Boolean = false,
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    onOpenPatientExam: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(accountId) { mutableStateOf("") }
    var filter by rememberSaveable(accountId) { mutableIntStateOf(0) } // 0: tất cả, 1: có lịch hôm nay, 2: đang chờ, từ 3: loại khám
    val encounterType = EncounterType.entries.getOrNull(filter - 3)
    var uiState by remember(accountId) { mutableStateOf<UiState<RecordsData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var dialog by remember(accountId) { mutableStateOf<RecordDialog?>(null) }
    var dialogError by remember(accountId) { mutableStateOf<String?>(null) }
    var isBusy by remember(accountId) { mutableStateOf(false) }
    var notice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    var showScanner by remember(accountId) { mutableStateOf(false) }
    val bookings = remember(context, repository) {
        repository?.let { BookingCheckInRepository(context, appointmentRepository = it) }
    }

    AutoRefreshEffect(key = accountId, intervalMillis = 10_000, enabled = repository != null) { reloadKey++ }

    LaunchedEffect(accountId, repository, query, encounterType, reloadKey) {
        if (repository == null || bookings == null || accountId <= 0L) {
            uiState = UiState.Empty(title = "Chưa đăng nhập", message = "Đăng nhập tài khoản bác sĩ để xem hồ sơ.")
            return@LaunchedEffect
        }
        if (query.isNotBlank()) delay(250) // chờ gõ xong rồi mới tìm
        val loaded: UiState<RecordsData> = withContext(Dispatchers.IO) {
            try {
                val todayIso = LocalDate.now().toString()
                UiState.Success(
                    RecordsData(
                        patients = repository.searchPatients(query.trim(), accountId),
                        duplicates = repository.findPotentialDuplicates(accountId),
                        today = bookings.getClinicQueueForStaff(accountId).filter { it.dateIso <= todayIso }
                            .asReversed().associateBy { it.patientId },
                        ofType = encounterType?.let { type ->
                            type to repository.searchPatients(query.trim(), accountId, type).map { it.id }.toSet()
                        }
                    )
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("PatientRecords", "Could not load records", error)
                UiState.Error(title = "Không thể tải hồ sơ", message = "Có lỗi khi đọc dữ liệu. Bấm Thử lại, nếu vẫn lỗi hãy mở lại ứng dụng.")
            }
        }
        if (loaded !is UiState.Error || uiState !is UiState.Success) uiState = loaded
    }

    fun open(next: RecordDialog) {
        dialogError = null
        dialog = next
    }

    /** [action] trả về null khi thành công, ngược lại là thông báo lỗi. */
    fun run(success: String, action: MedCareRepository.() -> String?) {
        val store = repository ?: return
        if (isBusy) return
        isBusy = true
        dialogError = null
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    store.action()
                } catch (exception: ApiException) {
                    exception.message ?: "Máy chủ chưa xử lý được yêu cầu."
                } catch (exception: SQLException) {
                    Log.e("PatientRecords", "Could not save", exception)
                    "Không lưu được dữ liệu. Vui lòng thử lại."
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

    fun pickAccount() {
        val store = repository ?: return
        if (isBusy) return
        isBusy = true
        scope.launch {
            val accounts = withContext(Dispatchers.IO) {
                runCatching { store.getPatientAccountOptionsForDoctor(accountId) }
            }
            isBusy = false
            accounts.onSuccess { open(RecordDialog.PickAccount(it)) }
                .onFailure { notice = ActionNotice("Không tải được danh sách tài khoản. Vui lòng thử lại.", true) }
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) showScanner = true
        else notice = ActionNotice("Cần quyền camera để quét mã. Bật quyền trong Cài đặt của máy rồi thử lại.", true)
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        MedCareTopBar(
            roleSubtitle = "Hồ sơ bệnh nhân",
            roleBadge = "Bác sĩ",
            hasAlertNotifications = hasUnreadNotifications,
            showNotificationDot = false,
            onNotificationClick = onNotificationClick,
            onProfileClick = onProfileClick
        )
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MedCareNotice(notice = notice, onDismiss = { notice = null })
            MedCareSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Mã hồ sơ, CCCD, SĐT hoặc họ tên",
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MedCareTonalButton(
                    text = "Quét mã QR",
                    icon = Icons.Default.QrCodeScanner,
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            showScanner = true
                        } else {
                            cameraPermission.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                MedCarePrimaryButton(
                    text = "Tạo hồ sơ",
                    icon = Icons.Default.PersonAdd,
                    onClick = { open(RecordDialog.Create) },
                    modifier = Modifier.weight(1f)
                )
            }
            TextButton(onClick = ::pickAccount, enabled = !isBusy) { Text("Tạo hồ sơ cho tài khoản đã đăng ký") }
        }
        val data = (uiState as? UiState.Success)?.data
        if (data == null) {
            Box(modifier = Modifier.padding(16.dp)) {
                MedCareStateContent(state = uiState, loadingMessage = "Đang tải hồ sơ...", onRetry = { reloadKey++ }) {}
            }
        } else {
            val waiting = data.today.filterValues { it.status == "DANG_CHO_KHAM" || it.status == "DANG_KHAM" }
            val shown = when (filter) {
                1 -> data.patients.filter { it.id in data.today }
                2 -> data.patients.filter { it.id in waiting }
                in 3..5 -> data.ofType?.takeIf { it.first == encounterType }?.second.orEmpty()
                    .let { ids -> data.patients.filter { it.id in ids } }
                else -> data.patients
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MedCareFilterChip("Tất cả", filter == 0, { filter = 0 }, count = data.patients.size)
                        MedCareFilterChip("Có lịch hôm nay", filter == 1, { filter = 1 }, count = data.patients.count { it.id in data.today })
                        MedCareFilterChip("Đang chờ", filter == 2, { filter = 2 }, count = data.patients.count { it.id in waiting })
                        EncounterType.entries.forEachIndexed { index, type ->
                            MedCareFilterChip(type.label, filter == index + 3, { filter = index + 3 })
                        }
                    }
                }
                items(data.duplicates, key = { group -> "dup-" + group.patients.joinToString("-") { it.id.toString() } + group.reason }) { group ->
                    MedCareCard(containerColor = MaterialTheme.medCareColors.warningContainer) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Có thể trùng hồ sơ",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.medCareColors.onWarningContainer
                                )
                                Text(
                                    "${group.reason}: ${group.patients.joinToString { it.medicalRecordCode }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.medCareColors.onWarningContainer
                                )
                            }
                            TextButton(onClick = { open(RecordDialog.Merge(group)) }) { Text("Xem và gộp") }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        MedCareEmptyState(title = "Không có hồ sơ phù hợp", message = "Thử từ khóa khác hoặc chọn Tất cả.")
                    }
                }
                items(shown, key = { it.id }) { patient ->
                    PatientCard(
                        patient = patient,
                        visit = data.today[patient.id],
                        onOpen = { onOpenPatientExam(patient.id) },
                        onEdit = { open(RecordDialog.Edit(patient)) },
                        onDelete = { open(RecordDialog.Delete(patient)) },
                        onChangeStatus = { visit -> open(RecordDialog.ChangeStatus(visit)) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }

    if (showScanner) {
        QrCheckInScannerDialog(
            isCheckingIn = isBusy,
            onDismiss = { if (!isBusy) showScanner = false },
            onQrPayload = { payload ->
                isBusy = true
                scope.launch {
                    val card = payload.trim()
                    var patientToOpen: Long? = null
                    val result = withContext(Dispatchers.IO) {
                        // Thẻ KCB chứa mã hồ sơ; mã lịch hẹn bắt đầu bằng MEDCARE-QR.
                        if (!card.startsWith("MEDCARE-QR")) {
                            patientToOpen = runCatching { repository?.searchPatients(card, accountId) }.getOrNull()
                                ?.firstOrNull { it.medicalRecordCode.equals(card, ignoreCase = true) }?.id
                        }
                        if (patientToOpen != null) null else bookings?.checkInWithQr(card, accountId)
                    }
                    isBusy = false
                    showScanner = false
                    when (result) {
                        is BookingActionResult.Success -> notice = ActionNotice(result.message)
                        is BookingActionResult.Error -> notice = ActionNotice(result.message, true)
                        null -> Unit
                    }
                    patientToOpen?.let(onOpenPatientExam)
                    reloadKey++
                }
            }
        )
    }

    when (val current = dialog) {
        RecordDialog.Create -> PatientFormDialog(null, isBusy, dialogError, { dialog = null }) { form ->
            run("Đã tạo hồ sơ của ${form.name.trim()}.") {
                createPatient(accountId, form.name, form.identityCard, form.isoBirthDate, form.gender, form.phone, form.address).errorOrNull()
            }
        }
        is RecordDialog.PickAccount -> PickAccountDialog(current.accounts, { dialog = null }) { account ->
            val linked = account.patient
            if (linked == null) {
                open(RecordDialog.CreateForAccount(account))
            } else {
                dialog = null
                onOpenPatientExam(linked.id)
            }
        }
        is RecordDialog.CreateForAccount -> PatientFormDialog(
            null, isBusy, dialogError, { dialog = null }, "Tài khoản ${current.account.username}"
        ) { form ->
            run("Đã tạo hồ sơ của ${form.name.trim()}.") {
                createPatientForAccount(
                    accountId, current.account.accountId,
                    form.name, form.identityCard, form.isoBirthDate, form.gender, form.phone, form.address
                ).errorOrNull()
            }
        }
        is RecordDialog.Edit -> PatientFormDialog(current.patient, isBusy, dialogError, { dialog = null }) { form ->
            run("Đã cập nhật hồ sơ của ${form.name.trim()}.") {
                updatePatient(
                    accountId, current.patient.id, form.name, form.identityCard, form.isoBirthDate, form.gender, form.phone, form.address
                ).errorOrNull()
            }
        }
        is RecordDialog.Delete -> DeletePatientDialog(current.patient, isBusy, dialogError, { dialog = null }) { password ->
            run("Đã xóa hồ sơ của ${current.patient.fullName}.") {
                deletePatientWithPasswordCheck(accountId, current.patient.id, password).errorOrNull()
            }
        }
        is RecordDialog.Merge -> MergePatientDialog(current.group, isBusy, dialogError, { dialog = null }) { primary, duplicate ->
            run("Đã gộp ${duplicate.medicalRecordCode} vào ${primary.medicalRecordCode}.") {
                (mergePatientRecords(accountId, primary.id, duplicate.id) as? MergePatientResult.Error)?.message
            }
        }
        is RecordDialog.ChangeStatus -> VisitStatusDialog(
            current.visit, isBusy, dialogError, { dialog = null },
            onOpenRecord = {
                dialog = null
                onOpenPatientExam(current.visit.patientId)
            }
        ) { status ->
            run("Đã chuyển lượt khám của ${current.visit.patientName} sang ${AppointmentStatus.label(status)}.") {
                (bookings?.advanceQueueStatus(accountId, current.visit.appointmentId, status) as? BookingActionResult.Error)?.message
            }
        }
        null -> Unit
    }
}

private fun PatientOperationResult.errorOrNull(): String? = (this as? PatientOperationResult.Error)?.message

@Composable
private fun PatientCard(
    patient: Patient,
    visit: QueueEntry?,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onChangeStatus: (QueueEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    MedCareCard(onClick = onOpen, modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(patient.fullName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        patient.medicalRecordCode,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                visit?.let { MedCareStatusBadge(text = AppointmentStatus.label(it.status)) }
            }
            Text(
                listOfNotNull(
                    patient.gender,
                    patient.dateOfBirth?.takeIf(String::isNotBlank)?.let { "sinh ${ClinicSchedule.formatDate(it)}" },
                    patient.phone?.takeIf(String::isNotBlank)?.let { "SĐT $it" },
                    patient.identityCard?.takeIf(String::isNotBlank)?.let { "CCCD $it" }
                ).joinToString(", ").ifEmpty { "Chưa có thông tin liên hệ" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpen) { Text("Mở bệnh án") }
                visit?.takeIf { AppointmentStatus.nextStatuses(it.status).isNotEmpty() }?.let {
                    TextButton(onClick = { onChangeStatus(it) }) { Text("Đổi trạng thái") }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Sửa hồ sơ ${patient.fullName}") }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Xóa hồ sơ ${patient.fullName}", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun PickAccountDialog(
    accounts: List<PatientAccountOption>,
    onDismiss: () -> Unit,
    onSelect: (PatientAccountOption) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chọn tài khoản bệnh nhân") },
        text = {
            if (accounts.isEmpty()) {
                Text("Chưa có tài khoản bệnh nhân nào.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(accounts, key = { it.accountId }) { account ->
                        MedCareCard(onClick = { onSelect(account) }) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(account.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${account.username}, " + if (account.patient == null) "chưa có hồ sơ" else "đã có hồ sơ, chạm để mở",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}

internal data class PatientForm(
    val name: String,
    val identityCard: String,
    val isoBirthDate: String,
    val gender: String,
    val phone: String,
    val address: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatientFormDialog(
    patient: Patient?,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    subtitle: String? = patient?.medicalRecordCode,
    onSave: (PatientForm) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(patient?.fullName.orEmpty()) }
    var card by rememberSaveable { mutableStateOf(patient?.identityCard.orEmpty()) }
    var birthDate by rememberSaveable { mutableStateOf(patient?.dateOfBirth?.let(ClinicSchedule::formatDate).orEmpty()) }
    var gender by rememberSaveable { mutableStateOf(patient?.gender.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(patient?.phone.orEmpty()) }
    var address by rememberSaveable { mutableStateOf(patient?.address.orEmpty()) }
    val nameError = ProfileValidation.nameError(name)
    val cardError = ProfileValidation.identityCardError(card)
    val dateError = ProfileValidation.dateError(birthDate, "Ngày sinh", allowFuture = false, today = LocalDate.now())
    val phoneError = ProfileValidation.phoneError(phone)
    MedCareFormDialog(
        title = if (patient == null) "Tạo hồ sơ bệnh nhân" else "Sửa hồ sơ",
        subtitle = subtitle,
        confirmText = "Lưu hồ sơ",
        confirmEnabled = name.isNotBlank() && nameError == null && cardError == null && dateError == null && phoneError == null,
        isBusy = isBusy,
        error = error,
        onDismiss = onDismiss,
        onConfirm = {
            onSave(PatientForm(name, card.trim(), ProfileValidation.toIsoDate(birthDate).orEmpty(), gender, phone.trim(), address))
        }
    ) {
        MedCareFormSection("Thông tin cá nhân") {
            MedCareFormField("Họ và tên (bắt buộc)", name, { name = it }, maxLength = 100, errorText = nameError.takeIf { name.isNotEmpty() })
            MedCareDateField("Ngày sinh", birthDate, { birthDate = it }, errorText = dateError)
            Text("Giới tính", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Nam", "Nữ", "Khác").forEach { MedCareFilterChip(it, gender == it, { gender = it }) }
            }
            MedCareFormField("Số CCCD", card, { card = it }, keyboardType = KeyboardType.Number, maxLength = 12, errorText = cardError)
        }
        MedCareFormSection("Liên hệ") {
            MedCareFormField("Số điện thoại", phone, { phone = it }, keyboardType = KeyboardType.Phone, maxLength = 15, errorText = phoneError)
            MedCareFormField("Địa chỉ", address, { address = it }, maxLength = 300)
        }    }
}

@Composable
private fun MergePatientDialog(
    group: DuplicatePatientGroup,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onMerge: (primary: Patient, duplicate: Patient) -> Unit
) {
    if (group.patients.size < 2) return
    var primaryId by rememberSaveable { mutableLongStateOf(group.patients[0].id) }
    var duplicateId by rememberSaveable { mutableLongStateOf(group.patients[1].id) }
    MedCareFormDialog(
        title = "Gộp hồ sơ trùng",
        subtitle = group.reason,
        confirmText = "Gộp hồ sơ",
        isDestructive = true,
        isBusy = isBusy,
        error = error,
        onDismiss = onDismiss,
        onConfirm = {
            onMerge(group.patients.first { it.id == primaryId }, group.patients.first { it.id == duplicateId })
        }
    ) {
        Text(
            "Lịch khám, đơn thuốc, kết quả và dị ứng chuyển hết sang hồ sơ giữ lại. Không tách lại được sau khi gộp.",
            style = MaterialTheme.typography.bodyMedium
        )
        Text("Hồ sơ giữ lại", style = MaterialTheme.typography.titleSmall)
        group.patients.forEach { patient ->
            PatientChoice(patient, patient.id == primaryId) {
                primaryId = patient.id
                if (duplicateId == patient.id) duplicateId = group.patients.first { it.id != patient.id }.id
            }
        }
        HorizontalDivider()
        Text("Hồ sơ sẽ gộp vào", style = MaterialTheme.typography.titleSmall)
        group.patients.filter { it.id != primaryId }.forEach { patient ->
            PatientChoice(patient, patient.id == duplicateId) { duplicateId = patient.id }
        }
    }
}

@Composable
private fun PatientChoice(patient: Patient, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text("${patient.fullName} (${patient.medicalRecordCode})", style = MaterialTheme.typography.titleSmall)
            Text(
                "CCCD ${patient.identityCard ?: "chưa có"}, sinh ${patient.dateOfBirth?.let(ClinicSchedule::formatDate) ?: "chưa rõ"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DeletePatientDialog(
    patient: Patient,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onDelete: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    MedCareFormDialog(
        title = "Xóa hồ sơ bệnh nhân?",
        subtitle = "${patient.fullName}, ${patient.medicalRecordCode}",
        confirmText = "Xóa hồ sơ",
        confirmEnabled = password.isNotEmpty(),
        isDestructive = true,
        isBusy = isBusy,
        error = error,
        onDismiss = onDismiss,
        onConfirm = { onDelete(password) }
    ) {
        Text("Hồ sơ không còn trong danh sách và tài khoản bệnh nhân bị khóa. Nhập mật khẩu của bạn để xác nhận.")
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Mật khẩu bác sĩ") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (visible) "Ẩn mật khẩu" else "Hiện mật khẩu"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorPatientRecordsScreenPreview() {
    MedCareTheme { DoctorPatientRecordsScreen() }
}
