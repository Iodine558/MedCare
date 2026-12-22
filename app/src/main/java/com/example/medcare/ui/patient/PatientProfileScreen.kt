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
import androidx.compose.material.icons.filled.Language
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.medcare.data.Charge
import com.example.medcare.data.AllergyOperationResult
import com.example.medcare.data.PatientAllergy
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
    val allergies: List<PatientAllergy>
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
    var showAllergyDeclarationDialog by remember(accountId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(accountId, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (repository != null && accountId >= 0L) {
                reloadKey++
            }
        }
    }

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
                    charges = emptyList(),
                    allergies = emptyList()
                )
            )
            return@LaunchedEffect
        }
        uiState = UiState.Loading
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
                    val allergies = repository.getPatientAllergies(patient.id, accountId)
                    UiState.Success(PatientProfileData(patient, charges, allergies))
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
                                            "• ${it.code}: ${it.description} — ${it.amountMinor}đ (${it.status})"
                                        }
                                    }
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.HealthAndSafety,
                                title = "Bảo hiểm y tế",
                                subtitle = "Quản lý thông tin bảo hiểm (KAN-24)",
                                onClick = {
                                    activeFeaturePatient = patient
                                    activeFeature = PatientProfileFeature.HEALTH_INSURANCE
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.HealthAndSafety,
                                title = "Khai báo dị ứng",
                                subtitle = data.allergies
                                    .filter { it.id != 0L }
                                    .joinToString(" • ") { it.substance }
                                    .ifEmpty { "Gửi khai báo cho bác sĩ xác nhận" },
                                onClick = { showAllergyDeclarationDialog = true }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.FamilyRestroom,
                                title = "Hồ sơ người thân",
                                subtitle = "Thêm và quản lý người thân (KAN-24)",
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
                                onClick = {
                                    infoDialogTitle = "Thông báo & nhắc nhở"
                                    infoDialogBody = "Nhắc lịch tái khám và uống thuốc đang được bật."
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.Lock,
                                title = "Mật khẩu & bảo mật",
                                subtitle = "Phiên đăng nhập tự hết hạn sau 30 phút",
                                onClick = {
                                    infoDialogTitle = "Bảo mật tài khoản"
                                    infoDialogBody = "Hệ thống tự động khóa khi nhập sai quá 5 lần và hết phiên sau 30 phút."
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.Language,
                                title = "Ngôn ngữ",
                                badgeText = "Tiếng Việt",
                                onClick = {}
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
                                subtitle = "Quy trình khám, tra cứu CLS & lộ trình KAN-24/25",
                                onClick = handleHelpClick
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.SupportAgent,
                                title = "Liên hệ hỗ trợ",
                                subtitle = "Tổng đài 1900 8866",
                                onClick = {
                                    infoDialogTitle = "Liên hệ hỗ trợ"
                                    infoDialogBody = "Tổng đài hỗ trợ bệnh nhân MedCare: 1900 8866 (24/7)."
                                }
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

    if (showAllergyDeclarationDialog) {
        var substance by remember(accountId) { mutableStateOf("") }
        var reaction by remember(accountId) { mutableStateOf("") }
        var allergyError by remember(accountId) { mutableStateOf<String?>(null) }
        var isSubmittingAllergy by remember(accountId) { mutableStateOf(false) }

        val currentPatientId = (uiState as? UiState.Success)?.data?.patient?.id

        AlertDialog(
            onDismissRequest = {
                if (!isSubmittingAllergy) showAllergyDeclarationDialog = false
            },
            title = { Text("Khai báo dị ứng") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Khai báo chỉ được gửi đến bác sĩ; chưa tự động kích hoạt cảnh báo cho đến khi bác sĩ xác nhận.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = substance,
                        onValueChange = { substance = it },
                        label = { Text("Tác nhân dị ứng *") },
                        placeholder = { Text("Ví dụ: Penicillin") },
                        singleLine = true,
                        enabled = !isSubmittingAllergy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reaction,
                        onValueChange = { reaction = it },
                        label = { Text("Biểu hiện đã gặp") },
                        placeholder = { Text("Ví dụ: phát ban, nổi mề đay") },
                        enabled = !isSubmittingAllergy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    allergyError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isSubmittingAllergy && repository != null && currentPatientId != null,
                    onClick = {
                        val patientId = currentPatientId ?: return@TextButton
                        scope.launch {
                            isSubmittingAllergy = true
                            allergyError = null
                            val result = withContext(Dispatchers.IO) {
                                repository!!.submitPatientAllergyDeclaration(
                                    requestingAccountId = accountId,
                                    patientId = patientId,
                                    substance = substance,
                                    reaction = reaction
                                )
                            }
                            isSubmittingAllergy = false
                            when (result) {
                                is AllergyOperationResult.Success -> {
                                    showAllergyDeclarationDialog = false
                                    reloadKey++
                                    infoDialogTitle = "Đã gửi khai báo"
                                    infoDialogBody = "Khai báo dị ứng đã được gửi cho bác sĩ. Bác sĩ sẽ kiểm tra và xác nhận trước khi kích hoạt cảnh báo."
                                }
                                is AllergyOperationResult.Error -> allergyError = result.message
                            }
                        }
                    }
                ) {
                    Text(if (isSubmittingAllergy) "Đang gửi..." else "Gửi khai báo")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSubmittingAllergy,
                    onClick = { showAllergyDeclarationDialog = false }
                ) {
                    Text("Hủy")
                }
            }
        )
    }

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
                        val result = withContext(Dispatchers.IO) {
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
                        }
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
    var dateOfBirth by remember(patient.id) { mutableStateOf(patient.dateOfBirth.orEmpty()) }
    var gender by remember(patient.id) { mutableStateOf(patient.gender.orEmpty()) }
    var phone by remember(patient.id) { mutableStateOf(patient.phone.orEmpty()) }
    var address by remember(patient.id) { mutableStateOf(patient.address.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chỉnh sửa thông tin cá nhân") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Họ và tên *") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Số điện thoại") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Địa chỉ") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dateOfBirth,
                    onValueChange = { dateOfBirth = it },
                    label = { Text("Ngày sinh (YYYY-MM-DD)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gender,
                    onValueChange = { gender = it },
                    label = { Text("Giới tính") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(fullName, dateOfBirth, gender, phone, address) },
                enabled = !isSaving,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Lưu thay đổi")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Hủy")
            }
        }
    )
}

@Preview(showBackground = true)
@Composable
fun PatientProfileScreenPreview() {
    MedCareTheme {
        PatientProfileScreen()
    }
}
