package com.example.medcare.ui.patient

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.example.medcare.data.Allergy
import com.example.medcare.data.AllergyOperationResult
import com.example.medcare.data.ClinicLabels
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.ProfileValidation
import com.example.medcare.ui.components.AutoRefreshEffect
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareFormField
import com.example.medcare.ui.components.dialHotline
import com.example.medcare.ui.components.openNotificationSettings
import java.time.LocalDate
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Charge
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientOperationResult
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareDangerButton
import com.example.medcare.ui.components.MedCareLogoutDialog
import com.example.medcare.ui.components.MedCareMenuRow
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PatientProfileData(
    val patient: Patient,
    val charges: List<Charge>,
    val allergies: List<Allergy> = emptyList(),
    val declaredAllergies: Int = 0
)

private data class PatientProfileEditData(
    val patient: Patient,
    val errorMessage: String? = null
)

private enum class PatientProfileFeature {
    HEALTH_INSURANCE,
    RELATIVES
}

@Composable
fun PatientProfileScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onLogout: () -> Unit = {},
    onHelpClick: (() -> Unit)? = null,
    onNotificationClick: () -> Unit = {},
    hasUnreadNotifications: Boolean = false
) {
    var showInternalHelp by remember(accountId) { mutableStateOf(false) }
    var activeFeature by remember(accountId) { mutableStateOf<PatientProfileFeature?>(null) }
    var activeFeaturePatient by remember(accountId) { mutableStateOf<Patient?>(null) }
    val handleHelpClick = onHelpClick ?: { showInternalHelp = true }

    BackHandler(enabled = activeFeature != null) {
        activeFeature = null
        activeFeaturePatient = null
    }

    if (showInternalHelp) {
        PatientHelpScreen(onBack = { showInternalHelp = false })
        return
    }

    val featurePatient = activeFeaturePatient
    when {
        featurePatient != null && activeFeature == PatientProfileFeature.HEALTH_INSURANCE -> {
            PatientHealthInsuranceScreen(
                patient = featurePatient,
                accountId = accountId,
                repository = repository,
                onBack = {
                    activeFeature = null
                    activeFeaturePatient = null
                }
            )
            return
        }
        featurePatient != null && activeFeature == PatientProfileFeature.RELATIVES -> {
            PatientRelativesScreen(
                patient = featurePatient,
                accountId = accountId,
                repository = repository,
                onBack = {
                    activeFeature = null
                    activeFeaturePatient = null
                }
            )
            return
        }
    }

    var uiState by remember(accountId) { mutableStateOf<UiState<PatientProfileData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showLogoutDialog by remember(accountId) { mutableStateOf(false) }
    var showCardQrDialog by remember(accountId) { mutableStateOf(false) }
    var infoDialogTitle by remember(accountId) { mutableStateOf<String?>(null) }
    var infoDialogBody by remember(accountId) { mutableStateOf<String?>(null) }
    var editingProfile by remember(accountId) { mutableStateOf<PatientProfileEditData?>(null) }
    var isSavingProfile by remember(accountId) { mutableStateOf(false) }
    var isDeclaringAllergy by remember(accountId) { mutableStateOf(false) }
    var allergyError by remember(accountId) { mutableStateOf<String?>(null) }
    var isSendingAllergy by remember(accountId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    AutoRefreshEffect(key = accountId, intervalMillis = 15_000, enabled = repository != null) { reloadKey++ }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(
                PatientProfileData(
                    patient = Patient(
                        id = 1L,
                        accountId = 1L,
                        medicalRecordCode = "MR-DEMO-001",
                        fullName = "Nguyễn Minh An",
                        dateOfBirth = "1995-04-18",
                        gender = "Nữ",
                        phone = "0900000001",
                        address = "123 Hư cấu, Quận 1"
                    ),
                    charges = emptyList()
                )
            )
            return@LaunchedEffect
        }
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientByAccountId(accountId)
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ cá nhân",
                        message = "Không tìm thấy thông tin bệnh nhân cho tài khoản hiện tại."
                    )
                } else {
                    val charges = repository.getChargesForPatient(patient.id, accountId)
                    UiState.Success(
                        PatientProfileData(
                            patient, charges, repository.getAllergiesForPatient(patient.id, accountId),
                            repository.getPendingAllergyDeclarations(patient.id, accountId).size
                        )
                    )
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải hồ sơ cá nhân",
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
            .padding(bottom = 84.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "CÁ NHÂN • BỆNH NHÂN",
            onNotificationClick = onNotificationClick,
            showNotificationDot = hasUnreadNotifications,
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column {
                Text(
                    text = "Cá nhân",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = "Quản lý tài khoản và thông tin sức khỏe",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải hồ sơ cá nhân...",
                onRetry = { reloadKey++ }
            ) { data ->
                val patient = data.patient

                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(30.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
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
                                    text = "Mã HS: ${patient.medicalRecordCode} • ${patient.phone ?: "Chưa có SĐT"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (!patient.address.isNullOrBlank()) {
                                    Text(
                                        text = patient.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        MedCareTonalButton(
                            text = "Chỉnh sửa thông tin cá nhân",
                            icon = Icons.Default.Edit,
                            onClick = {
                                editingProfile = PatientProfileEditData(patient)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (data.allergies.isNotEmpty()) {
                    MedCareAlertBanner(
                        icon = Icons.Default.Warning,
                        title = "Dị ứng đã ghi nhận",
                        message = data.allergies.joinToString("\n") { allergy ->
                            listOfNotNull(
                                "${allergy.substance} (${ClinicLabels.severity(allergy.severity).lowercase()})",
                                allergy.reaction?.takeIf(String::isNotBlank)
                            ).joinToString(": ")
                        } + "\nBáo cho nhân viên y tế trước khi dùng thuốc mới."
                    )
                }

                // Digital Card
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareSectionHeader(title = "Hồ sơ & thẻ y tế")

                    MedCareCard(containerColor = MaterialTheme.colorScheme.primary) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "THẺ KHÁM CHỮA BỆNH",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Icon(
                                    imageVector = Icons.Default.CreditCard,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Column {
                                Text(
                                    text = patient.fullName,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = patient.medicalRecordCode,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            MedCareTonalButton(
                                text = "Xem mã QR thẻ KCB",
                                icon = Icons.Default.QrCode,
                                containerColor = MaterialTheme.colorScheme.onPrimary,
                                contentColor = MaterialTheme.colorScheme.primary,
                                onClick = { showCardQrDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    MedCareCard {
                        Column {
                            MedCareMenuRow(
                                icon = Icons.Default.Receipt,
                                title = "Viện phí & Hóa đơn",
                                subtitle = "${data.charges.size} hóa đơn đã ghi nhận",
                                onClick = {
                                    infoDialogTitle = "Viện phí & Hóa đơn"
                                    infoDialogBody = if (data.charges.isEmpty()) {
                                        "Chưa có hóa đơn viện phí nào."
                                    } else {
                                        data.charges.joinToString("\n") {
                                            "${it.description}\nBạn trả ${ClinicLabels.money(it.patientMinor)}, BHYT trả ${ClinicLabels.money(it.insuranceMinor)}. " +
                                                "${ClinicLabels.charge(it.status)}, mã ${it.code}\n"
                                        }
                                    }
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.Warning,
                                title = "Khai báo dị ứng",
                                subtitle = if (data.declaredAllergies > 0) {
                                    "${data.declaredAllergies} khai báo chờ bác sĩ xác nhận"
                                } else {
                                    "Báo thuốc hoặc chất bạn từng dị ứng"
                                },
                                onClick = {
                                    allergyError = null
                                    isDeclaringAllergy = true
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.HealthAndSafety,
                                title = "Bảo hiểm y tế",
                                subtitle = "Thông tin thẻ và hạn sử dụng",
                                onClick = {
                                    activeFeaturePatient = patient
                                    activeFeature = PatientProfileFeature.HEALTH_INSURANCE
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.FamilyRestroom,
                                title = "Hồ sơ người thân",
                                subtitle = "Thêm và quản lý người thân",
                                onClick = {
                                    activeFeaturePatient = patient
                                    activeFeature = PatientProfileFeature.RELATIVES
                                }
                            )
                        }
                    }
                }

                // Account Settings
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareSectionHeader(title = "Cài đặt tài khoản")
                    MedCareCard {
                        Column {
                            MedCareMenuRow(
                                icon = Icons.Default.NotificationsActive,
                                title = "Thông báo & nhắc nhở",
                                subtitle = "Bật quyền để nhận nhắc uống thuốc và lịch khám",
                                onClick = { context.openNotificationSettings() }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.Lock,
                                title = "Mật khẩu & bảo mật",
                                subtitle = "Khóa tạm thời khi nhập sai nhiều lần",
                                onClick = {
                                    infoDialogTitle = "Bảo mật tài khoản"
                                    infoDialogBody = "Nhập sai mật khẩu 5 lần, tài khoản bị khóa 5 phút. Ứng dụng giữ đăng nhập đến khi bạn đăng xuất, nên hãy đăng xuất nếu dùng chung máy. Muốn đổi mật khẩu, gọi 1900 8866."
                                }
                            )
                        }
                    }
                }

                // Help & Info
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareSectionHeader(title = "Hỗ trợ & thông tin")
                    MedCareCard {
                        Column {
                            MedCareMenuRow(
                                icon = Icons.AutoMirrored.Filled.Help,
                                title = "Hướng dẫn sử dụng & Trợ giúp",
                                subtitle = "Quy trình khám và câu hỏi thường gặp",
                                onClick = handleHelpClick
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.SupportAgent,
                                title = "Liên hệ hỗ trợ",
                                subtitle = "Tổng đài 1900 8866",
                                onClick = { context.dialHotline() }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.PrivacyTip,
                                title = "Điều khoản & quyền riêng tư",
                                onClick = {
                                    infoDialogTitle = "Quyền riêng tư"
                                    infoDialogBody = "Dữ liệu bệnh án được phân quyền nghiêm ngặt theo vai trò và chỉ hiển thị cho chủ sở hữu hợp lệ."
                                }
                            )
                        }
                    }
                }

                // Sign out
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareDangerButton(
                        text = "Đăng xuất",
                        onClick = { showLogoutDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "MedCare • Chăm sóc sức khỏe của bạn",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }

                if (showCardQrDialog) {
                    PatientCardQrDialog(patient = patient, onDismiss = { showCardQrDialog = false })
                }
            }
        }
    }

    MedCareLogoutDialog(
        visible = showLogoutDialog,
        roleDescription = "ứng dụng MedCare",
        onDismiss = { showLogoutDialog = false },
        onConfirmLogout = {
            showLogoutDialog = false
            onLogout()
        }
    )

    if (infoDialogTitle != null && infoDialogBody != null) {
        AlertDialog(
            onDismissRequest = {
                infoDialogTitle = null
                infoDialogBody = null
            },
            title = { Text(infoDialogTitle!!) },
            text = { Text(infoDialogBody!!) },
            confirmButton = {
                TextButton(
                    onClick = {
                        infoDialogTitle = null
                        infoDialogBody = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Đóng")
                }
            }
        )
    }

    val declaringPatient = (uiState as? UiState.Success)?.data?.patient
    if (isDeclaringAllergy && declaringPatient != null && repository != null) {
        var substance by remember { mutableStateOf("") }
        var reaction by remember { mutableStateOf("") }
        MedCareFormDialog(
            title = "Khai báo dị ứng",
            confirmText = "Gửi khai báo",
            confirmEnabled = substance.isNotBlank(),
            isBusy = isSendingAllergy,
            error = allergyError,
            onDismiss = { isDeclaringAllergy = false },
            onConfirm = {
                scope.launch {
                    isSendingAllergy = true
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            repository.submitPatientAllergyDeclaration(accountId, declaringPatient.id, substance, reaction)
                        }.getOrElse { AllergyOperationResult.Error("Không gửi được khai báo. Vui lòng thử lại.") }
                    }
                    isSendingAllergy = false
                    when (result) {
                        is AllergyOperationResult.Success -> {
                            isDeclaringAllergy = false
                            infoDialogTitle = "Đã gửi khai báo"
                            infoDialogBody = "Bác sĩ sẽ kiểm tra và xác nhận trước khi dị ứng này được dùng để cảnh báo kê đơn."
                            reloadKey++
                        }
                        is AllergyOperationResult.Error -> allergyError = result.message
                    }
                }
            }
        ) {
            MedCareFormField("Thuốc hoặc chất gây dị ứng", substance, { substance = it }, maxLength = 100)
            MedCareFormField(
                "Biểu hiện", reaction, { reaction = it }, maxLength = 300, placeholder = "Phát ban, khó thở, sưng môi"
            )
        }
    }

    editingProfile?.let { editData ->
        PatientProfileEditDialog(
            patient = editData.patient,
            errorMessage = editData.errorMessage,
            isSaving = isSavingProfile,
            onDismiss = {
                if (!isSavingProfile) {
                    editingProfile = null
                }
            },
            onConfirm = { fullName, dateOfBirth, gender, phone, address ->
                if (repository == null || accountId < 0L) {
                    editingProfile = null
                } else {
                    scope.launch {
                        isSavingProfile = true
                        val result = withContext(Dispatchers.IO) { runCatching {
                            repository.updatePatient(
                                requestingAccountId = accountId,
                                patientId = editData.patient.id,
                                fullName = fullName,
                                identityCard = editData.patient.identityCard,
                                dateOfBirth = dateOfBirth,
                                gender = gender,
                                phone = phone,
                                address = address
                            )
                        }.getOrElse { PatientOperationResult.Error("Không lưu được. Kiểm tra kết nối rồi thử lại.") } }
                        isSavingProfile = false
                        when (result) {
                            is PatientOperationResult.Success -> {
                                editingProfile = null
                                reloadKey++
                                infoDialogTitle = "Cập nhật thành công"
                                infoDialogBody = "Thông tin cá nhân của bạn đã được lưu."
                            }
                            is PatientOperationResult.Error -> {
                                editingProfile = editData.copy(errorMessage = result.message)
                            }
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun PatientProfileEditDialog(
    patient: Patient,
    errorMessage: String?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (fullName: String, dateOfBirth: String, gender: String, phone: String, address: String) -> Unit
) {
    var fullName by remember(patient.id) { mutableStateOf(patient.fullName) }
    var dateOfBirth by remember(patient.id) { mutableStateOf(patient.dateOfBirth?.let(ClinicSchedule::formatDate).orEmpty()) }
    var gender by remember(patient.id) { mutableStateOf(patient.gender.orEmpty()) }
    var phone by remember(patient.id) { mutableStateOf(patient.phone.orEmpty()) }
    var address by remember(patient.id) { mutableStateOf(patient.address.orEmpty()) }

    val dateError = ProfileValidation.dateError(dateOfBirth, "Ngày sinh", allowFuture = false, today = LocalDate.now())
    val phoneError = ProfileValidation.phoneError(phone)
    val nameError = ProfileValidation.nameError(fullName)
    MedCareFormDialog(
        title = "Sửa thông tin cá nhân",
        confirmText = "Lưu thay đổi",
        confirmEnabled = fullName.isNotBlank() && nameError == null && dateError == null && phoneError == null,
        isBusy = isSaving,
        error = errorMessage,
        onDismiss = onDismiss,
        onConfirm = {
            onConfirm(fullName.trim(), ProfileValidation.toIsoDate(dateOfBirth).orEmpty(), gender, phone.trim(), address.trim())
        }
    ) {
        MedCareFormField("Họ và tên", fullName, { fullName = it }, maxLength = 100, errorText = nameError)
        MedCareFormField("Số điện thoại", phone, { phone = it }, keyboardType = KeyboardType.Phone, maxLength = 15, errorText = phoneError)
        MedCareFormField("Địa chỉ", address, { address = it }, maxLength = 300)
        MedCareFormField("Ngày sinh", dateOfBirth, { dateOfBirth = it }, maxLength = 10, placeholder = "18/04/1995", errorText = dateError)
        GenderChips(gender) { gender = it }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenderChips(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Nam", "Nữ", "Khác").forEach { MedCareFilterChip(it, selected == it, { onSelect(it) }) }
    }
}
@Preview(showBackground = true)
@Composable
fun PatientProfileScreenPreview() {
    MedCareTheme {
        PatientProfileScreen()
    }
}
